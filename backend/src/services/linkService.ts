import crypto from 'node:crypto';
import type { Database } from '../db/client.js';
import type { UserRecord } from '../types/domain.js';
import {
  generateLinkCode,
  generateToken,
  generateUnlinkCode,
  normalizeCodeInput,
  normalizeUuid,
  sha256Hex,
  timingSafeEqualStr,
} from '../utils/crypto.js';
import {
  AppError,
  BadRequestError,
  ConflictError,
  NotFoundError,
  ServiceUnavailableError,
  UnauthorizedError,
} from '../utils/errors.js';
import type { RealtimeHub } from '../websocket/hub.js';
import type { ActivityService } from './activityService.js';

const CODE_TTL_MS = 10 * 60 * 1000;
const UNLINK_CODE_TTL_MS = 5 * 60 * 1000;
const MAX_UNLINK_ATTEMPTS = 5;

export function offlinePlayerUuid(username: string): string {
  const hash = crypto.createHash('md5').update(`OfflinePlayer:${username}`, 'utf8').digest();
  hash[6] = (hash[6] & 0x0f) | 0x30;
  hash[8] = (hash[8] & 0x3f) | 0x80;
  const hex = hash.toString('hex');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

interface LinkCodeRow {
  code: string;
  direction: 'discord_to_mc' | 'mc_to_discord';
  user_id: string | null;
  player_uuid: string | null;
  player_username: string | null;
  expires_at: string;
  used_at: string | null;
}

export class LinkService {
  constructor(
    private readonly db: Database,
    private readonly hub: RealtimeHub,
    private readonly activity: ActivityService,
    private readonly enqueuePluginEvent?: (type: 'link:completed' | 'link:revoked', payload: unknown) => void
  ) {}

  async initiateFromUser(userId: string) {
    const existing = await this.db.queryOne<{ id: string }>('SELECT id FROM linked_accounts WHERE user_id = ?', [
      userId,
    ]);
    if (existing) {
      throw new ConflictError('Your Discord account is already linked to a Minecraft account', 'ALREADY_LINKED');
    }

    const now = new Date();
    const expiresAt = new Date(now.getTime() + CODE_TTL_MS).toISOString();
    const code = generateLinkCode('VSP');

    await this.db.transaction(async (tx) => {
      await tx.execute(
        `DELETE FROM link_codes WHERE user_id = ? AND direction = 'discord_to_mc' AND used_at IS NULL`,
        [userId]
      );
      await tx.execute(
        `INSERT INTO link_codes (code, direction, user_id, player_uuid, player_username, expires_at, used_at, created_at)
         VALUES (?, 'discord_to_mc', ?, NULL, NULL, ?, NULL, ?)`,
        [code, userId, expiresAt, now.toISOString()]
      );
    });

    return { code, expiresAt, command: `/link ${code}` };
  }

  async initiateFromDiscordBot(discordProfile: {
    discordId: string;
    username: string;
    globalName?: string | null;
    avatar?: string | null;
  }) {
    const user = await this.upsertDiscordUser(discordProfile);
    return this.initiateFromUser(user.id);
  }

  async initiateFromPlugin(uuidRaw: string, username: string) {
    const uuid = normalizeUuid(uuidRaw);
    const existing = await this.db.queryOne<{ id: string }>('SELECT id FROM linked_accounts WHERE player_uuid = ?', [
      uuid,
    ]);
    if (existing) {
      throw new ConflictError('This Minecraft account is already linked to a Discord account', 'ALREADY_LINKED');
    }

    const now = new Date();
    const expiresAt = new Date(now.getTime() + CODE_TTL_MS).toISOString();
    const code = generateLinkCode('MC');

    await this.db.transaction(async (tx) => {
      await this.ensurePlayerExists(tx, uuid, username, now.toISOString());
      await tx.execute(
        `DELETE FROM link_codes WHERE player_uuid = ? AND direction = 'mc_to_discord' AND used_at IS NULL`,
        [uuid]
      );
      await tx.execute(
        `INSERT INTO link_codes (code, direction, user_id, player_uuid, player_username, expires_at, used_at, created_at)
         VALUES (?, 'mc_to_discord', NULL, ?, ?, ?, NULL, ?)`,
        [code, uuid, username, expiresAt, now.toISOString()]
      );
    });

    return { code, expiresAt };
  }

  async verifyFromPlugin(rawCode: string, uuidRaw: string, username: string) {
    const code = rawCode.trim().toUpperCase();
    const uuid = normalizeUuid(uuidRaw);
    const now = new Date();

    const result = await this.db.transaction(async (tx) => {
      const codeRow = await tx.queryOne<LinkCodeRow>('SELECT * FROM link_codes WHERE code = ?', [code]);
      if (!codeRow || codeRow.direction !== 'discord_to_mc') {
        throw new BadRequestError('Invalid verification code', 'INVALID_LINK_CODE');
      }
      if (codeRow.used_at) {
        throw new BadRequestError('This verification code has already been used', 'CODE_ALREADY_USED');
      }
      if (new Date(codeRow.expires_at).getTime() < now.getTime()) {
        throw new BadRequestError('This verification code has expired', 'CODE_EXPIRED');
      }
      if (!codeRow.user_id) {
        throw new BadRequestError('Malformed verification code', 'INVALID_LINK_CODE');
      }

      const conflictUser = await tx.queryOne<{ id: string }>('SELECT id FROM linked_accounts WHERE user_id = ?', [
        codeRow.user_id,
      ]);
      if (conflictUser) {
        throw new ConflictError('That Discord account is already linked', 'ALREADY_LINKED');
      }

      const conflictPlayer = await tx.queryOne<{ id: string }>(
        'SELECT id FROM linked_accounts WHERE player_uuid = ?',
        [uuid]
      );
      if (conflictPlayer) {
        throw new ConflictError('This Minecraft account is already linked to another Discord user', 'ALREADY_LINKED');
      }

      await this.ensurePlayerExists(tx, uuid, username, now.toISOString());

      const linkId = crypto.randomUUID();
      await tx.execute(
        `INSERT INTO linked_accounts (id, user_id, player_uuid, linked_via, verified_at)
         VALUES (?, ?, ?, 'discord_to_minecraft', ?)`,
        [linkId, codeRow.user_id, uuid, now.toISOString()]
      );
      await tx.execute('UPDATE link_codes SET used_at = ?, player_uuid = ?, player_username = ? WHERE code = ?', [
        now.toISOString(),
        uuid,
        username,
        code,
      ]);

      const user = await tx.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [codeRow.user_id]);
      return { linkId, user, uuid, username, verifiedAt: now.toISOString() };
    });

    await this.emitLinkCompleted(result);
    return {
      linked: true,
      playerUuid: result.uuid,
      playerUsername: result.username,
      discordUsername: result.user?.discord_username ?? 'Unknown',
      discordId: result.user?.discord_id ?? null,
    };
  }

  async verifyFromUser(userId: string, rawCode: string, via: 'web' | 'minecraft_to_discord' = 'minecraft_to_discord') {
    const code = rawCode.trim().toUpperCase();
    const now = new Date();

    const result = await this.db.transaction(async (tx) => {
      const codeRow = await tx.queryOne<LinkCodeRow>('SELECT * FROM link_codes WHERE code = ?', [code]);
      if (!codeRow || codeRow.direction !== 'mc_to_discord') {
        throw new BadRequestError('Invalid verification code', 'INVALID_LINK_CODE');
      }
      if (codeRow.used_at) {
        throw new BadRequestError('This verification code has already been used', 'CODE_ALREADY_USED');
      }
      if (new Date(codeRow.expires_at).getTime() < now.getTime()) {
        throw new BadRequestError('This verification code has expired', 'CODE_EXPIRED');
      }
      if (!codeRow.player_uuid || !codeRow.player_username) {
        throw new BadRequestError('Malformed verification code', 'INVALID_LINK_CODE');
      }

      const conflictUser = await tx.queryOne<{ id: string }>('SELECT id FROM linked_accounts WHERE user_id = ?', [
        userId,
      ]);
      if (conflictUser) {
        throw new ConflictError('Your Discord account is already linked', 'ALREADY_LINKED');
      }

      const conflictPlayer = await tx.queryOne<{ id: string }>(
        'SELECT id FROM linked_accounts WHERE player_uuid = ?',
        [codeRow.player_uuid]
      );
      if (conflictPlayer) {
        throw new ConflictError('This Minecraft account is already linked', 'ALREADY_LINKED');
      }

      const linkId = crypto.randomUUID();
      await tx.execute(
        `INSERT INTO linked_accounts (id, user_id, player_uuid, linked_via, verified_at)
         VALUES (?, ?, ?, ?, ?)`,
        [linkId, userId, codeRow.player_uuid, via, now.toISOString()]
      );
      await tx.execute('UPDATE link_codes SET used_at = ?, user_id = ? WHERE code = ?', [
        now.toISOString(),
        userId,
        code,
      ]);

      const user = await tx.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [userId]);
      return {
        linkId,
        user,
        uuid: codeRow.player_uuid,
        username: codeRow.player_username,
        verifiedAt: now.toISOString(),
      };
    });

    await this.emitLinkCompleted(result);
    return {
      linked: true,
      playerUuid: result.uuid,
      playerUsername: result.username,
      verifiedAt: result.verifiedAt,
    };
  }

  async verifyFromDiscordBot(
    discordProfile: {
      discordId: string;
      username: string;
      globalName?: string | null;
      avatar?: string | null;
    },
    code: string
  ) {
    const user = await this.upsertDiscordUser(discordProfile);
    return this.verifyFromUser(user.id, code, 'minecraft_to_discord');
  }

  async unlinkByUser(userId: string) {
    const existing = await this.db.queryOne<{
      id: string;
      player_uuid: string;
      discord_id: string;
      discord_username: string;
    }>(
      `SELECT la.id, la.player_uuid, u.discord_id, u.discord_username
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       WHERE la.user_id = ?`,
      [userId]
    );
    if (!existing) {
      throw new NotFoundError('No linked Minecraft account found', 'NOT_LINKED');
    }
    await this.db.execute('DELETE FROM linked_accounts WHERE id = ?', [existing.id]);

    await this.activity.log({
      source: 'auth',
      eventType: 'account_unlinked',
      message: `${existing.discord_username} unlinked their Minecraft account`,
      actorId: userId,
    });

    this.hub.sendToUser(userId, 'user:unlinked', { playerUuid: existing.player_uuid });
    const pluginDelivered = this.hub.sendToPlugin('link:revoked', { playerUuid: existing.player_uuid });
    if (pluginDelivered === 0) {
      this.enqueuePluginEvent?.('link:revoked', { playerUuid: existing.player_uuid });
    }
    this.hub.sendToBot('link:revoked', {
      discordId: existing.discord_id,
      playerUuid: existing.player_uuid,
    });
  }

  async linkFromClientOAuth(
    userId: string,
    mcUuidRaw: string,
    mcUsername: string,
    linkedVia: string = 'fabric_oauth_mojang'
  ) {
    const uuid = normalizeUuid(mcUuidRaw);
    const now = new Date().toISOString();

    const result = await this.db.transaction(async (tx) => {
      const existingByUser = await tx.queryOne<{ id: string; player_uuid: string; verified_at: string }>(
        'SELECT id, player_uuid, verified_at FROM linked_accounts WHERE user_id = ?',
        [userId]
      );
      if (existingByUser) {
        if (existingByUser.player_uuid === uuid) {
          await this.ensurePlayerExists(tx, uuid, mcUsername, now);
          const user = await tx.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [userId]);
          return {
            alreadyLinked: true,
            linkId: existingByUser.id,
            user,
            uuid,
            username: mcUsername,
            verifiedAt: existingByUser.verified_at,
          };
        }
        throw new ConflictError(
          'Your Discord account is already linked to a different Minecraft account.',
          'ALREADY_LINKED_OTHER_MC'
        );
      }

      const existingByPlayer = await tx.queryOne<{ id: string; user_id: string }>(
        'SELECT id, user_id FROM linked_accounts WHERE player_uuid = ?',
        [uuid]
      );
      if (existingByPlayer && existingByPlayer.user_id !== userId) {
        throw new ConflictError(
          'This Minecraft account is already linked to another Discord account.',
          'MC_ALREADY_LINKED'
        );
      }

      await this.ensurePlayerExists(tx, uuid, mcUsername, now);
      const linkId = crypto.randomUUID();
      await tx.execute(
        `INSERT INTO linked_accounts (id, user_id, player_uuid, linked_via, verified_at, link_status, last_verification_status)
         VALUES (?, ?, ?, ?, ?, 'active', 'unknown')`,
        [linkId, userId, uuid, linkedVia, now]
      );
      const user = await tx.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [userId]);
      return { alreadyLinked: false, linkId, user, uuid, username: mcUsername, verifiedAt: now };
    });

    if (!result.alreadyLinked) {
      await this.emitLinkCompleted(result);
    }

    return {
      linked: true,
      alreadyLinked: result.alreadyLinked,
      playerUuid: result.uuid,
      playerUsername: result.username,
      verifiedAt: result.verifiedAt,
    };
  }

  async linkFromClientProfile(
    userId: string,
    input: { uuid: string; username: string; offlineMode?: boolean }
  ) {
    const cleanName = input.username.trim();
    if (!cleanName) {
      throw new BadRequestError('Minecraft username is required.', 'INVALID_USERNAME');
    }
    const targetUuid = input.offlineMode
      ? offlinePlayerUuid(cleanName)
      : normalizeUuid(input.uuid);

    return this.linkFromClientOAuth(
      userId,
      targetUuid,
      cleanName,
      input.offlineMode ? 'fabric_client_offline' : 'fabric_client'
    );
  }

  async requestUnlinkWithDm(userId: string) {
    const existing = await this.db.queryOne<{
      id: string;
      player_uuid: string;
      player_username: string;
      discord_id: string;
      discord_username: string;
    }>(
      `SELECT la.id, la.player_uuid, p.username AS player_username, u.discord_id, u.discord_username
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       JOIN players p ON p.uuid = la.player_uuid
       WHERE la.user_id = ?`,
      [userId]
    );
    if (!existing) {
      throw new NotFoundError('No linked Minecraft account found', 'NOT_LINKED');
    }

    if (!this.hub.getHealth().botConnected) {
      throw new ServiceUnavailableError(
        'Discord bot is currently offline and cannot send your confirmation DM. Please try again shortly.',
        'BOT_UNAVAILABLE'
      );
    }

    const txId = crypto.randomUUID();
    const code = generateUnlinkCode();
    const normalizedCode = normalizeCodeInput(code);
    const txSecret = generateToken(24);
    const now = new Date();
    const expiresAt = new Date(now.getTime() + UNLINK_CODE_TTL_MS).toISOString();

    await this.db.transaction(async (tx) => {
      await tx.execute(
        `UPDATE unlink_transactions
         SET status = 'cancelled', last_error = 'Superseded by a new unlink request'
         WHERE user_id = ? AND status = 'pending'`,
        [userId]
      );
      await tx.execute(
        `INSERT INTO unlink_transactions (
          id, user_id, discord_id, player_uuid, player_username,
          code_hash, tx_secret_hash, status, dm_delivered, attempts,
          last_error, expires_at, used_at, created_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', 0, 0, NULL, ?, NULL, ?)`,
        [
          txId,
          userId,
          existing.discord_id,
          existing.player_uuid,
          existing.player_username,
          sha256Hex(normalizedCode),
          sha256Hex(txSecret),
          expiresAt,
          now.toISOString(),
        ]
      );
    });

    await this.activity.log({
      source: 'auth',
      eventType: 'unlink_requested',
      message: `${existing.discord_username} requested secure DM unlink for ${existing.player_username}`,
      metadata: { transactionId: txId, playerUuid: existing.player_uuid },
      actorId: userId,
    });

    const deliveredToBot = this.hub.sendToBot('unlink:send_dm', {
      transactionId: txId,
      discordId: existing.discord_id,
      playerUuid: existing.player_uuid,
      playerUsername: existing.player_username,
      code,
      expiresAt,
    });

    if (deliveredToBot === 0) {
      await this.db.execute(
        `UPDATE unlink_transactions SET status = 'dm_failed', last_error = 'Discord bot disconnected' WHERE id = ?`,
        [txId]
      );
      throw new ServiceUnavailableError(
        'Discord bot is currently offline and cannot send your confirmation DM.',
        'BOT_UNAVAILABLE'
      );
    }

    return {
      transactionId: txId,
      txSecret,
      status: 'pending' as const,
      expiresAt,
      message: 'A 5-minute confirmation code has been sent to your Discord DMs.',
    };
  }

  async markUnlinkDmDelivery(transactionId: string, delivered: boolean, error?: string) {
    if (delivered) {
      await this.db.execute('UPDATE unlink_transactions SET dm_delivered = 1, last_error = NULL WHERE id = ?', [
        transactionId,
      ]);
      return;
    }
    await this.db.execute(
      `UPDATE unlink_transactions SET dm_delivered = 0, status = 'dm_failed', last_error = ? WHERE id = ? AND status = 'pending'`,
      [error || 'Unable to deliver DM. Please enable Direct Messages from server members.', transactionId]
    );
  }

  async confirmUnlinkWithCode(params: { discordId: string; code: string; transactionId?: string }) {
    const normalizedInput = normalizeCodeInput(params.code);
    if (normalizedInput.length < 6) {
      throw new BadRequestError('Invalid confirmation code format', 'INVALID_UNLINK_CODE');
    }

    const row = params.transactionId
      ? await this.db.queryOne<{
          id: string;
          user_id: string;
          discord_id: string;
          player_uuid: string;
          player_username: string;
          code_hash: string;
          status: string;
          attempts: number;
          expires_at: string;
          used_at: string | null;
        }>(
          `SELECT * FROM unlink_transactions WHERE id = ? AND discord_id = ?`,
          [params.transactionId, params.discordId]
        )
      : await this.db.queryOne<{
          id: string;
          user_id: string;
          discord_id: string;
          player_uuid: string;
          player_username: string;
          code_hash: string;
          status: string;
          attempts: number;
          expires_at: string;
          used_at: string | null;
        }>(
          `SELECT * FROM unlink_transactions
           WHERE discord_id = ? AND status = 'pending'
           ORDER BY created_at DESC LIMIT 1`,
          [params.discordId]
        );

    if (!row || row.discord_id !== params.discordId) {
      throw new NotFoundError('No pending unlink confirmation found for your Discord account.', 'NO_PENDING_UNLINK');
    }

    if (row.used_at || row.status === 'completed') {
      throw new BadRequestError('This confirmation code has already been used.', 'UNLINK_CODE_USED');
    }

    if (row.status === 'cancelled' || row.status === 'dm_failed') {
      throw new BadRequestError(row.status === 'cancelled' ? 'This unlink request was cancelled.' : 'Unlink request is no longer active.', 'UNLINK_NOT_PENDING');
    }

    const nowMs = Date.now();
    if (row.status === 'expired' || new Date(row.expires_at).getTime() < nowMs) {
      await this.db.execute(`UPDATE unlink_transactions SET status = 'expired' WHERE id = ? AND status = 'pending'`, [
        row.id,
      ]);
      throw new BadRequestError('This confirmation code has expired. Please request a new one.', 'UNLINK_CODE_EXPIRED');
    }

    const inputHash = sha256Hex(normalizedInput);
    if (!timingSafeEqualStr(inputHash, row.code_hash)) {
      const nextAttempts = row.attempts + 1;
      if (nextAttempts >= MAX_UNLINK_ATTEMPTS) {
        await this.db.execute(
          `UPDATE unlink_transactions
           SET attempts = ?, status = 'cancelled', last_error = 'Maximum confirmation attempts exceeded'
           WHERE id = ?`,
          [nextAttempts, row.id]
        );
        throw new BadRequestError(
          'Too many invalid confirmation attempts. Please request a new unlink code.',
          'UNLINK_TOO_MANY_ATTEMPTS'
        );
      }
      await this.db.execute(
        `UPDATE unlink_transactions SET attempts = ?, last_error = 'Invalid confirmation code entered' WHERE id = ?`,
        [nextAttempts, row.id]
      );
      throw new BadRequestError(
        `Invalid confirmation code (${MAX_UNLINK_ATTEMPTS - nextAttempts} attempts remaining).`,
        'INVALID_UNLINK_CODE'
      );
    }

    const nowIso = new Date(nowMs).toISOString();
    await this.db.transaction(async (tx) => {
      const updated = await tx.execute(
        `UPDATE unlink_transactions SET status = 'completed', used_at = ?, last_error = NULL
         WHERE id = ? AND status = 'pending' AND used_at IS NULL`,
        [nowIso, row.id]
      );
      if (updated.changes === 0) {
        throw new BadRequestError('This confirmation code has already been used.', 'UNLINK_CODE_USED');
      }
      await tx.execute('DELETE FROM linked_accounts WHERE user_id = ?', [row.user_id]);
      await tx.execute('UPDATE users SET token_version = token_version + 1, updated_at = ? WHERE id = ?', [
        nowIso,
        row.user_id,
      ]);
    });

    await this.activity.log({
      source: 'auth',
      eventType: 'account_unlinked',
      message: `Verified DM unlink for ${row.player_username} (Discord ${row.discord_id})`,
      metadata: { transactionId: row.id, playerUuid: row.player_uuid, discordId: row.discord_id },
      actorId: row.user_id,
    });

    this.hub.sendToUser(row.user_id, 'user:unlinked', { playerUuid: row.player_uuid });
    const pluginDelivered = this.hub.sendToPlugin('link:revoked', { playerUuid: row.player_uuid });
    if (pluginDelivered === 0) {
      this.enqueuePluginEvent?.('link:revoked', { playerUuid: row.player_uuid });
    }
    this.hub.sendToBot('link:revoked', {
      discordId: row.discord_id,
      playerUuid: row.player_uuid,
      playerUsername: row.player_username,
    });

    return {
      ok: true,
      playerUuid: row.player_uuid,
      playerUsername: row.player_username,
    };
  }

  async cancelUnlinkFromBot(discordId: string, transactionId?: string) {
    const nowIso = new Date().toISOString();
    const res = transactionId
      ? await this.db.execute(
          `UPDATE unlink_transactions SET status = 'cancelled', last_error = 'Cancelled by user in Discord DM'
           WHERE id = ? AND discord_id = ? AND status = 'pending'`,
          [transactionId, discordId]
        )
      : await this.db.execute(
          `UPDATE unlink_transactions SET status = 'cancelled', last_error = 'Cancelled by user in Discord DM'
           WHERE discord_id = ? AND status = 'pending'`,
          [discordId]
        );
    if (res.changes === 0) {
      throw new NotFoundError('No pending unlink request found to cancel.', 'NO_PENDING_UNLINK');
    }
    await this.activity.log({
      source: 'discord',
      eventType: 'unlink_cancelled',
      message: `Discord user ${discordId} cancelled pending unlink request`,
      metadata: { transactionId: transactionId ?? null, cancelledAt: nowIso },
    });
    return { ok: true };
  }

  async getUnlinkStatus(transactionId: string, txSecret: string) {
    const row = await this.db.queryOne<{
      id: string;
      tx_secret_hash: string;
      status: string;
      dm_delivered: number;
      attempts: number;
      last_error: string | null;
      expires_at: string;
      used_at: string | null;
    }>('SELECT * FROM unlink_transactions WHERE id = ?', [transactionId]);

    if (!row || !timingSafeEqualStr(sha256Hex(txSecret), row.tx_secret_hash)) {
      throw new UnauthorizedError('Invalid unlink transaction token', 'INVALID_UNLINK_TX');
    }

    let status = row.status;
    if (status === 'pending' && new Date(row.expires_at).getTime() < Date.now()) {
      status = 'expired';
      await this.db.execute(`UPDATE unlink_transactions SET status = 'expired' WHERE id = ? AND status = 'pending'`, [
        row.id,
      ]);
    }

    return {
      transactionId: row.id,
      status,
      dmDelivered: Boolean(row.dm_delivered),
      attempts: row.attempts,
      lastError: row.last_error,
      expiresAt: row.expires_at,
      usedAt: row.used_at,
    };
  }

  async unlinkByDiscordId(discordId: string) {
    const user = await this.db.queryOne<{ id: string }>('SELECT id FROM users WHERE discord_id = ?', [discordId]);
    if (!user) throw new NotFoundError('No linked account found for your Discord user', 'NOT_LINKED');
    await this.unlinkByUser(user.id);
  }

  async adminListLinks(search?: string) {
    const params: unknown[] = [];
    let where = '';
    if (search && search.trim()) {
      where = 'WHERE LOWER(p.username) LIKE LOWER(?) OR LOWER(u.discord_username) LIKE LOWER(?)';
      params.push(`%${search.trim()}%`, `%${search.trim()}%`);
    }

    return this.db.query<{
      id: string;
      linked_via: string;
      verified_at: string;
      user_id: string;
      discord_id: string;
      discord_username: string;
      player_uuid: string;
      player_username: string;
    }>(
      `SELECT la.id, la.linked_via, la.verified_at,
              u.id AS user_id, u.discord_id, u.discord_username,
              p.uuid AS player_uuid, p.username AS player_username
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       JOIN players p ON p.uuid = la.player_uuid
       ${where}
       ORDER BY la.verified_at DESC
       LIMIT 100`,
      params
    );
  }

  async adminRevokeLink(linkId: string, actorId: string) {
    const existing = await this.db.queryOne<{ id: string; user_id: string; player_uuid: string }>(
      'SELECT id, user_id, player_uuid FROM linked_accounts WHERE id = ?',
      [linkId]
    );
    if (!existing) throw new NotFoundError('Account link not found');

    await this.db.execute('DELETE FROM linked_accounts WHERE id = ?', [linkId]);
    await this.activity.log({
      source: 'admin',
      eventType: 'admin_unlink',
      message: `Admin revoked account link ${linkId}`,
      metadata: { playerUuid: existing.player_uuid },
      actorId,
    });

    this.hub.sendToUser(existing.user_id, 'user:unlinked', { playerUuid: existing.player_uuid });
    const pluginDelivered = this.hub.sendToPlugin('link:revoked', { playerUuid: existing.player_uuid });
    if (pluginDelivered === 0) {
      this.enqueuePluginEvent?.('link:revoked', { playerUuid: existing.player_uuid });
    }
  }

  private async upsertDiscordUser(profile: {
    discordId: string;
    username: string;
    globalName?: string | null;
    avatar?: string | null;
  }): Promise<UserRecord> {
    const now = new Date().toISOString();
    const existing = await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE discord_id = ?', [
      profile.discordId,
    ]);
    if (existing) {
      await this.db.execute(
        `UPDATE users SET discord_username = ?, discord_global_name = ?, discord_avatar = ?, updated_at = ? WHERE id = ?`,
        [profile.username, profile.globalName ?? null, profile.avatar ?? null, now, existing.id]
      );
      return (await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [existing.id]))!;
    }
    const id = crypto.randomUUID();
    await this.db.execute(
      `INSERT INTO users (id, discord_id, discord_username, discord_global_name, discord_avatar, role, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, 'user', ?, ?)`,
      [id, profile.discordId, profile.username, profile.globalName ?? null, profile.avatar ?? null, now, now]
    );
    return (await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [id]))!;
  }

  private async ensurePlayerExists(
    tx: {
      queryOne: <T>(sql: string, params?: unknown[]) => Promise<T | null>;
      execute: (sql: string, params?: unknown[]) => Promise<{ changes: number }>;
    },
    uuid: string,
    username: string,
    now: string
  ) {
    const existing = await tx.queryOne<{ uuid: string }>('SELECT uuid FROM players WHERE uuid = ?', [uuid]);
    if (!existing) {
      await tx.execute(
        `INSERT INTO players (uuid, username, first_join, last_seen, is_online, updated_at)
         VALUES (?, ?, ?, ?, 0, ?)`,
        [uuid, username, now, now, now]
      );
    } else {
      await tx.execute('UPDATE players SET username = ?, updated_at = ? WHERE uuid = ?', [username, now, uuid]);
    }
  }

  private async emitLinkCompleted(result: {
    linkId: string;
    user: UserRecord | null;
    uuid: string;
    username: string;
    verifiedAt: string;
  }) {
    if (result.user) {
      await this.activity.log({
        source: 'auth',
        eventType: 'account_linked',
        message: `Linked Discord ${result.user.discord_username} ↔ Minecraft ${result.username}`,
        actorId: result.user.id,
      });

      this.hub.sendToUser(result.user.id, 'user:linked', {
        playerUuid: result.uuid,
        playerUsername: result.username,
        verifiedAt: result.verifiedAt,
      });

      this.hub.sendToBot('link:completed', {
        discordId: result.user.discord_id,
        discordUsername: result.user.discord_username,
        playerUuid: result.uuid,
        playerUsername: result.username,
      });
    }

    const pluginDelivered = this.hub.sendToPlugin('link:completed', {
      playerUuid: result.uuid,
      playerUsername: result.username,
      discordUsername: result.user?.discord_username ?? null,
    });
    if (pluginDelivered === 0) {
      this.enqueuePluginEvent?.('link:completed', {
        playerUuid: result.uuid,
        playerUsername: result.username,
        discordUsername: result.user?.discord_username ?? null,
      });
    }
  }
}
