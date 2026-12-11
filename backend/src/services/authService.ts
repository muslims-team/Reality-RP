import crypto from 'node:crypto';
import jwt from 'jsonwebtoken';
import type { AppEnv } from '../config/env.js';
import type { Database } from '../db/client.js';
import type { UserRecord } from '../types/domain.js';
import {
  generateHexChallenge,
  generateToken,
  normalizeUuid,
  sha256Hex,
  timingSafeEqualStr,
} from '../utils/crypto.js';
import { AppError, BadRequestError, NotFoundError, UnauthorizedError } from '../utils/errors.js';
import type { ActivityService } from './activityService.js';
import type { LinkService } from './linkService.js';

interface DiscordTokenResponse {
  access_token: string;
  token_type: string;
  expires_in: number;
  scope: string;
}

interface DiscordUserResponse {
  id: string;
  username: string;
  global_name?: string | null;
  avatar?: string | null;
}

interface ClientAuthTransactionRow {
  id: string;
  oauth_state: string;
  challenge_id: string;
  poll_secret_hash: string;
  callback_port: number;
  claimed_username: string | null;
  verified_mc_uuid: string | null;
  verified_mc_username: string | null;
  mc_proof_status: string;
  user_id: string | null;
  exchange_code_hash: string | null;
  status: string;
  error_code: string | null;
  error_message: string | null;
  expires_at: string;
  completed_at: string | null;
  created_at: string;
}

const CLIENT_TX_TTL_MS = 5 * 60 * 1000;

export class AuthService {
  constructor(
    private readonly db: Database,
    private readonly env: AppEnv,
    private readonly activity: ActivityService,
    private readonly linkService?: LinkService
  ) {}

  isOAuthConfigured(): boolean {
    return Boolean(this.env.DISCORD_CLIENT_ID && this.env.DISCORD_CLIENT_SECRET);
  }

  async createDiscordAuthorizeUrl(): Promise<string> {
    if (!this.isOAuthConfigured()) {
      throw new BadRequestError(
        'Discord OAuth2 is not configured on the backend yet',
        'OAUTH_NOT_CONFIGURED'
      );
    }

    const state = generateToken(24);
    const now = new Date();
    const expiresAt = new Date(now.getTime() + 10 * 60 * 1000).toISOString();

    await this.db.execute(
      `INSERT INTO oauth_states (id, kind, payload_json, expires_at, created_at)
       VALUES (?, 'oauth_state', NULL, ?, ?)`,
      [state, expiresAt, now.toISOString()]
    );

    const params = new URLSearchParams({
      client_id: this.env.DISCORD_CLIENT_ID,
      redirect_uri: this.env.DISCORD_REDIRECT_URI,
      response_type: 'code',
      scope: 'identify',
      state,
      prompt: 'consent',
    });

    return `https://discord.com/api/oauth2/authorize?${params.toString()}`;
  }

  async startClientAuth(input: { callbackPort: number; username?: string }) {
    if (!this.isOAuthConfigured()) {
      throw new BadRequestError(
        'Discord OAuth2 is not configured on the backend yet',
        'OAUTH_NOT_CONFIGURED'
      );
    }

    const txId = crypto.randomUUID();
    const oauthState = generateToken(24);
    const challengeId = generateHexChallenge(20);
    const pollSecret = generateToken(24);
    const now = new Date();
    const expiresAt = new Date(now.getTime() + CLIENT_TX_TTL_MS).toISOString();

    await this.db.transaction(async (tx) => {
      await tx.execute(
        `INSERT INTO client_auth_transactions (
          id, oauth_state, challenge_id, poll_secret_hash, callback_port, claimed_username,
          mc_proof_status, status, expires_at, created_at
        ) VALUES (?, ?, ?, ?, ?, ?, 'pending', 'pending', ?, ?)`,
        [
          txId,
          oauthState,
          challengeId,
          sha256Hex(pollSecret),
          input.callbackPort,
          input.username ?? null,
          expiresAt,
          now.toISOString(),
        ]
      );

      await tx.execute(
        `INSERT INTO oauth_states (id, kind, payload_json, expires_at, created_at)
         VALUES (?, 'oauth_state', ?, ?, ?)`,
        [oauthState, JSON.stringify({ clientTxId: txId }), expiresAt, now.toISOString()]
      );
    });

    const params = new URLSearchParams({
      client_id: this.env.DISCORD_CLIENT_ID,
      redirect_uri: this.env.DISCORD_REDIRECT_URI,
      response_type: 'code',
      scope: 'identify',
      state: oauthState,
      prompt: 'consent',
    });

    return {
      transactionId: txId,
      challengeId,
      pollSecret,
      authorizeUrl: `https://discord.com/api/oauth2/authorize?${params.toString()}`,
      expiresAt,
    };
  }

  async verifyClientMojangProof(input: { transactionId: string; pollSecret: string; username: string }) {
    const tx = await this.requireValidClientTx(input.transactionId, input.pollSecret);
    if (tx.status !== 'pending') {
      throw new BadRequestError('Authentication transaction is no longer pending', 'TX_NOT_PENDING');
    }

    const url = `${this.env.MOJANG_SESSION_URL.replace(/\/$/, '')}/session/minecraft/hasJoined?username=${encodeURIComponent(
      input.username
    )}&serverId=${encodeURIComponent(tx.challenge_id)}`;

    let res: Response;
    try {
      res = await fetch(url, { signal: AbortSignal.timeout(5000) });
    } catch {
      await this.db.execute(
        `UPDATE client_auth_transactions SET mc_proof_status = 'unavailable' WHERE id = ?`,
        [tx.id]
      );
      return { verified: false, reason: 'MOJANG_UNREACHABLE' };
    }

    if (res.status !== 200) {
      await this.db.execute(
        `UPDATE client_auth_transactions SET mc_proof_status = 'unavailable' WHERE id = ?`,
        [tx.id]
      );
      return { verified: false, reason: 'MOJANG_PROOF_NOT_FOUND' };
    }

    const body = (await res.json()) as { id?: string; name?: string };
    if (!body.id || !body.name) {
      await this.db.execute(
        `UPDATE client_auth_transactions SET mc_proof_status = 'failed' WHERE id = ?`,
        [tx.id]
      );
      return { verified: false, reason: 'INVALID_MOJANG_RESPONSE' };
    }

    const uuid = normalizeUuid(body.id);
    await this.db.execute(
      `UPDATE client_auth_transactions
       SET verified_mc_uuid = ?, verified_mc_username = ?, mc_proof_status = 'verified'
       WHERE id = ?`,
      [uuid, body.name, tx.id]
    );

    return { verified: true, uuid, username: body.name };
  }

  async resolveClientErrorRedirect(state: string, errorCode: string): Promise<string | null> {
    if (!state) return null;
    const stateRow = await this.db.queryOne<{ id: string; payload_json: string | null }>(
      `SELECT id, payload_json FROM oauth_states WHERE id = ? AND kind = 'oauth_state'`,
      [state]
    );
    if (!stateRow || !stateRow.payload_json) return null;
    try {
      const parsed = JSON.parse(stateRow.payload_json) as { clientTxId?: string };
      if (!parsed.clientTxId) return null;
      await this.db.execute('DELETE FROM oauth_states WHERE id = ?', [state]);
      const tx = await this.db.queryOne<ClientAuthTransactionRow>(
        'SELECT * FROM client_auth_transactions WHERE id = ?',
        [parsed.clientTxId]
      );
      if (!tx) return null;
      await this.db.execute(
        `UPDATE client_auth_transactions
         SET status = 'failed', error_code = ?, error_message = 'Discord authorization was cancelled or denied'
         WHERE id = ? AND status = 'pending'`,
        [errorCode, tx.id]
      );
      return `http://127.0.0.1:${tx.callback_port}/callback?error=${encodeURIComponent(errorCode)}&tx=${encodeURIComponent(tx.id)}`;
    } catch {
      return null;
    }
  }

  async handleDiscordCallback(code: string, state: string): Promise<string> {
    const stateRow = await this.db.queryOne<{ id: string; payload_json: string | null; expires_at: string }>(
      `SELECT id, payload_json, expires_at FROM oauth_states WHERE id = ? AND kind = 'oauth_state'`,
      [state]
    );
    if (!stateRow) {
      throw new UnauthorizedError('Invalid OAuth2 state parameter', 'INVALID_OAUTH_STATE');
    }
    await this.db.execute('DELETE FROM oauth_states WHERE id = ?', [state]);

    let clientTxId: string | null = null;
    if (stateRow.payload_json) {
      try {
        const parsed = JSON.parse(stateRow.payload_json) as { clientTxId?: string };
        if (parsed.clientTxId) clientTxId = parsed.clientTxId;
      } catch {
        // Ignore malformed payload
      }
    }

    if (new Date(stateRow.expires_at).getTime() < Date.now()) {
      if (clientTxId) {
        const tx = await this.db.queryOne<ClientAuthTransactionRow>(
          'SELECT * FROM client_auth_transactions WHERE id = ?',
          [clientTxId]
        );
        if (tx) {
          await this.db.execute(
            `UPDATE client_auth_transactions SET status = 'expired', error_code = 'EXPIRED_OAUTH_STATE', error_message = 'Authentication session expired' WHERE id = ?`,
            [tx.id]
          );
          return `http://127.0.0.1:${tx.callback_port}/callback?error=EXPIRED_OAUTH_STATE&tx=${encodeURIComponent(tx.id)}`;
        }
      }
      throw new UnauthorizedError('OAuth2 login session expired. Please try again.', 'EXPIRED_OAUTH_STATE');
    }

    const tokenRes = await fetch('https://discord.com/api/v10/oauth2/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        client_id: this.env.DISCORD_CLIENT_ID,
        client_secret: this.env.DISCORD_CLIENT_SECRET,
        grant_type: 'authorization_code',
        code,
        redirect_uri: this.env.DISCORD_REDIRECT_URI,
      }),
    });

    if (!tokenRes.ok) {
      throw new UnauthorizedError('Failed to exchange Discord authorization code', 'DISCORD_TOKEN_ERROR');
    }
    const tokenJson = (await tokenRes.json()) as DiscordTokenResponse;

    const userRes = await fetch('https://discord.com/api/v10/users/@me', {
      headers: { Authorization: `${tokenJson.token_type} ${tokenJson.access_token}` },
    });

    if (!userRes.ok) {
      throw new UnauthorizedError('Failed to fetch Discord user profile', 'DISCORD_PROFILE_ERROR');
    }
    const discordUser = (await userRes.json()) as DiscordUserResponse;

    const user = await this.upsertUserFromDiscord(discordUser);

    if (clientTxId) {
      const tx = await this.db.queryOne<ClientAuthTransactionRow>(
        'SELECT * FROM client_auth_transactions WHERE id = ?',
        [clientTxId]
      );
      if (!tx || tx.status !== 'pending' || new Date(tx.expires_at).getTime() < Date.now()) {
        throw new UnauthorizedError('Client authentication transaction expired or invalid', 'INVALID_CLIENT_TX');
      }

      if (tx.verified_mc_uuid && tx.verified_mc_username && this.linkService) {
        try {
          await this.linkService.linkFromClientOAuth(user.id, tx.verified_mc_uuid, tx.verified_mc_username);
        } catch (err) {
          const codeStr = err instanceof AppError ? err.code : 'LINK_FAILED';
          const msgStr = err instanceof Error ? err.message : 'Unable to link Minecraft account';
          await this.db.execute(
            `UPDATE client_auth_transactions
             SET status = 'failed', user_id = ?, error_code = ?, error_message = ?
             WHERE id = ?`,
            [user.id, codeStr, msgStr, tx.id]
          );
          return `http://127.0.0.1:${tx.callback_port}/callback?error=${encodeURIComponent(
            codeStr
          )}&message=${encodeURIComponent(msgStr)}&tx=${encodeURIComponent(tx.id)}`;
        }
      }

      const exchangeCode = generateToken(24);
      const nowIso = new Date().toISOString();
      await this.db.execute(
        `UPDATE client_auth_transactions
         SET status = 'completed', user_id = ?, exchange_code_hash = ?, completed_at = ?
         WHERE id = ?`,
        [user.id, sha256Hex(exchangeCode), nowIso, tx.id]
      );

      await this.activity.log({
        source: 'auth',
        eventType: 'discord_login',
        message: `${user.discord_username} signed in via Fabric Mod Discord OAuth2`,
        metadata: { client: 'fabric_mod', mcVerified: Boolean(tx.verified_mc_uuid) },
        actorId: user.id,
      });

      return `http://127.0.0.1:${tx.callback_port}/callback?code=${encodeURIComponent(
        exchangeCode
      )}&tx=${encodeURIComponent(tx.id)}`;
    }

    const exchangeCode = generateToken(24);
    const now = new Date();
    const expiresAt = new Date(now.getTime() + 2 * 60 * 1000).toISOString();

    await this.db.execute(
      `INSERT INTO oauth_states (id, kind, payload_json, expires_at, created_at)
       VALUES (?, 'exchange_code', ?, ?, ?)`,
      [exchangeCode, JSON.stringify({ userId: user.id }), expiresAt, now.toISOString()]
    );

    await this.activity.log({
      source: 'auth',
      eventType: 'discord_login',
      message: `${user.discord_username} signed in via Discord OAuth2`,
      actorId: user.id,
    });

    return `${this.env.FRONTEND_URL.replace(/\/$/, '')}/auth/callback?code=${encodeURIComponent(exchangeCode)}`;
  }

  async exchangeClientAuthCode(input: { transactionId: string; code: string; pollSecret: string }) {
    const tx = await this.requireValidClientTx(input.transactionId, input.pollSecret);
    if (tx.status !== 'completed' || !tx.exchange_code_hash || !tx.user_id) {
      throw new UnauthorizedError('Invalid or already consumed authentication transaction', 'INVALID_EXCHANGE_CODE');
    }

    if (!timingSafeEqualStr(sha256Hex(input.code), tx.exchange_code_hash)) {
      throw new UnauthorizedError('Invalid authentication exchange code', 'INVALID_EXCHANGE_CODE');
    }

    const consumed = await this.db.execute(
      `UPDATE client_auth_transactions SET exchange_code_hash = NULL WHERE id = ? AND exchange_code_hash IS NOT NULL`,
      [tx.id]
    );
    if (consumed.changes === 0) {
      throw new UnauthorizedError('Login exchange code has already been used', 'INVALID_EXCHANGE_CODE');
    }

    const user = await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [tx.user_id]);
    if (!user) {
      throw new UnauthorizedError('User account not found');
    }

    return this.issueSession(user);
  }

  async getClientAuthStatus(transactionId: string, pollSecret: string) {
    const tx = await this.db.queryOne<ClientAuthTransactionRow>(
      'SELECT * FROM client_auth_transactions WHERE id = ?',
      [transactionId]
    );
    if (!tx || !timingSafeEqualStr(sha256Hex(pollSecret), tx.poll_secret_hash)) {
      throw new UnauthorizedError('Invalid authentication transaction token', 'INVALID_CLIENT_TX');
    }

    let status = tx.status;
    if (status === 'pending' && new Date(tx.expires_at).getTime() < Date.now()) {
      status = 'expired';
      await this.db.execute(`UPDATE client_auth_transactions SET status = 'expired' WHERE id = ? AND status = 'pending'`, [
        tx.id,
      ]);
    }

    return {
      transactionId: tx.id,
      status,
      mcProofStatus: tx.mc_proof_status,
      errorCode: tx.error_code,
      errorMessage: tx.error_message,
      expiresAt: tx.expires_at,
    };
  }

  private async requireValidClientTx(transactionId: string, pollSecret: string): Promise<ClientAuthTransactionRow> {
    const tx = await this.db.queryOne<ClientAuthTransactionRow>(
      'SELECT * FROM client_auth_transactions WHERE id = ?',
      [transactionId]
    );
    if (!tx || !timingSafeEqualStr(sha256Hex(pollSecret), tx.poll_secret_hash)) {
      throw new UnauthorizedError('Invalid authentication transaction token', 'INVALID_CLIENT_TX');
    }
    if (new Date(tx.expires_at).getTime() < Date.now()) {
      if (tx.status === 'pending') {
        await this.db.execute(`UPDATE client_auth_transactions SET status = 'expired' WHERE id = ?`, [tx.id]);
      }
      throw new UnauthorizedError('Authentication transaction expired', 'EXPIRED_CLIENT_TX');
    }
    return tx;
  }

  async exchangeOneTimeCode(code: string) {
    const row = await this.db.queryOne<{ id: string; payload_json: string | null; expires_at: string }>(
      `SELECT id, payload_json, expires_at FROM oauth_states WHERE id = ? AND kind = 'exchange_code'`,
      [code]
    );
    if (!row || !row.payload_json) {
      throw new UnauthorizedError('Invalid or already used login exchange code', 'INVALID_EXCHANGE_CODE');
    }
    await this.db.execute('DELETE FROM oauth_states WHERE id = ?', [code]);

    if (new Date(row.expires_at).getTime() < Date.now()) {
      throw new UnauthorizedError('Login exchange code expired', 'EXPIRED_EXCHANGE_CODE');
    }

    const { userId } = JSON.parse(row.payload_json) as { userId: string };
    const user = await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [userId]);
    if (!user) {
      throw new UnauthorizedError('User account not found');
    }

    return this.issueSession(user);
  }

  issueSession(user: UserRecord) {
    const token = jwt.sign(
      { sub: user.id, tv: user.token_version },
      this.env.JWT_SECRET,
      { expiresIn: this.env.JWT_EXPIRES_IN as jwt.SignOptions['expiresIn'] }
    );
    return { token, user: sanitizeUser(user) };
  }

  async revokeUserSessions(userId: string) {
    await this.db.execute('UPDATE users SET token_version = token_version + 1, updated_at = ? WHERE id = ?', [
      new Date().toISOString(),
      userId,
    ]);
  }

  async upsertUserFromDiscord(discordUser: DiscordUserResponse): Promise<UserRecord> {
    const now = new Date().toISOString();
    const isAdminEnv = this.env.adminDiscordIds.has(discordUser.id);
    const existing = await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE discord_id = ?', [discordUser.id]);

    if (existing) {
      const nextRole = isAdminEnv ? 'admin' : existing.role;
      await this.db.execute(
        `UPDATE users SET discord_username = ?, discord_global_name = ?, discord_avatar = ?, role = ?, updated_at = ? WHERE id = ?`,
        [
          discordUser.username,
          discordUser.global_name ?? null,
          discordUser.avatar ?? null,
          nextRole,
          now,
          existing.id,
        ]
      );
      return (await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [existing.id]))!;
    }

    const id = crypto.randomUUID();
    const role = isAdminEnv ? 'admin' : 'user';
    await this.db.execute(
      `INSERT INTO users (id, discord_id, discord_username, discord_global_name, discord_avatar, role, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      [id, discordUser.id, discordUser.username, discordUser.global_name ?? null, discordUser.avatar ?? null, role, now, now]
    );
    return (await this.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [id]))!;
  }
}

export function sanitizeUser(user: UserRecord) {
  return {
    id: user.id,
    discordId: user.discord_id,
    discordUsername: user.discord_username,
    discordGlobalName: user.discord_global_name,
    discordAvatar: user.discord_avatar,
    avatarUrl: user.discord_avatar
      ? `https://cdn.discordapp.com/avatars/${user.discord_id}/${user.discord_avatar}.png?size=128`
      : null,
    role: user.role,
    settings: {
      showProfilePublic: Boolean(user.show_profile_public),
      showDiscordOnProfile: Boolean(user.show_discord_on_profile),
    },
    createdAt: user.created_at,
  };
}
