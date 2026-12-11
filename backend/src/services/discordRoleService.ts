import crypto from 'node:crypto';
import type { AppEnv } from '../config/env.js';
import type { Database } from '../db/client.js';
import { normalizeUuid } from '../utils/crypto.js';
import type { RealtimeHub } from '../websocket/hub.js';
import type { ActivityService } from './activityService.js';
import type { ServerService } from './serverService.js';

export interface BotMemberCheckPayload {
  requestId: string;
  discordId: string;
  guildId: string;
  inGuild: boolean;
  roleIds: string[];
  username?: string;
  globalName?: string | null;
  avatar?: string | null;
  error?: string;
}

export interface AccessVerificationResult {
  authorized: boolean;
  linked: boolean;
  linkStatus: string;
  verificationStatus: string;
  reason: string;
  message: string;
  playerUuid: string | null;
  playerUsername: string | null;
  discordId: string | null;
  discordUsername: string | null;
  inGuild: boolean | null;
  roleIds: string[];
  lastVerifiedAt: string | null;
  liveChecked: boolean;
}

interface PendingBotCheck {
  resolve: (data: BotMemberCheckPayload) => void;
  reject: (err: Error) => void;
  timer: NodeJS.Timeout;
}

interface LinkedUserRow {
  link_id: string;
  user_id: string;
  player_uuid: string;
  player_username: string;
  linked_via: string;
  verified_at: string;
  link_status: string;
  last_verification_status: string;
  last_verified_at: string | null;
  discord_in_guild: number | null;
  discord_roles_json: string | null;
  discord_id: string;
  discord_username: string;
  discord_global_name: string | null;
  discord_avatar: string | null;
}

export class DiscordRoleService {
  private readonly pendingChecks = new Map<string, PendingBotCheck>();

  constructor(
    private readonly db: Database,
    private readonly env: AppEnv,
    private readonly hub: RealtimeHub,
    private readonly serverService: ServerService,
    private readonly activity: ActivityService,
    private readonly enqueuePluginEvent: (type: 'auth:member_updated', payload: unknown) => void
  ) {}

  resolveBotMemberCheck(payload: BotMemberCheckPayload): boolean {
    const pending = this.pendingChecks.get(payload.requestId);
    if (!pending) return false;
    clearTimeout(pending.timer);
    this.pendingChecks.delete(payload.requestId);
    if (payload.error) {
      pending.reject(new Error(payload.error));
    } else {
      pending.resolve(payload);
    }
    return true;
  }

  private requestBotMemberCheck(discordId: string, guildId: string, timeoutMs = 4500): Promise<BotMemberCheckPayload> {
    const requestId = crypto.randomUUID();
    const sent = this.hub.sendToBot('bot:check_member_roles', { requestId, discordId, guildId });
    if (sent === 0) {
      return Promise.reject(new Error('Discord bot is not connected'));
    }

    return new Promise<BotMemberCheckPayload>((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pendingChecks.delete(requestId);
        reject(new Error('Discord bot role verification timed out'));
      }, timeoutMs);
      this.pendingChecks.set(requestId, { resolve, reject, timer });
    });
  }

  async resolvePolicy(overrides?: {
    guildId?: string | null;
    requiredRoleIds?: string[];
    roleMatchMode?: 'any' | 'all';
  }) {
    const botCfg = await this.serverService.getBotConfig();
    const guildId = overrides?.guildId?.trim() || botCfg.discordGuildId || this.env.DISCORD_GUILD_ID || '';
    const requiredRoleIds =
      overrides?.requiredRoleIds && overrides.requiredRoleIds.length > 0
        ? overrides.requiredRoleIds
        : botCfg.requiredRoleIds.length > 0
          ? botCfg.requiredRoleIds
          : this.env.discordRequiredRoleIds;
    const roleMatchMode = overrides?.roleMatchMode || botCfg.roleMatchMode || this.env.DISCORD_ROLE_MATCH_MODE;
    return { guildId, requiredRoleIds, roleMatchMode };
  }

  evaluateMembershipAndRoles(
    inGuild: boolean,
    memberRoleIds: string[],
    requiredRoleIds: string[],
    matchMode: 'any' | 'all'
  ): { authorized: boolean; verificationStatus: string; reason: string; message: string } {
    if (!inGuild) {
      return {
        authorized: false,
        verificationStatus: 'not_in_guild',
        reason: 'NOT_IN_GUILD',
        message: 'You must join our official Discord server first.',
      };
    }

    if (requiredRoleIds.length > 0) {
      const held = new Set(memberRoleIds);
      const hasRequired =
        matchMode === 'all'
          ? requiredRoleIds.every((id) => held.has(id))
          : requiredRoleIds.some((id) => held.has(id));

      if (!hasRequired) {
        return {
          authorized: false,
          verificationStatus: 'missing_role',
          reason: 'MISSING_ROLE',
          message: 'You do not have the required Discord role to access this server.',
        };
      }
    }

    return {
      authorized: true,
      verificationStatus: 'verified',
      reason: 'AUTHORIZED',
      message: 'Discord membership and role requirements verified.',
    };
  }

  async verifyPlayerJoinAccess(params: {
    playerUuid: string;
    guildId?: string | null;
    requiredRoleIds?: string[];
    roleMatchMode?: 'any' | 'all';
  }): Promise<AccessVerificationResult> {
    const uuid = normalizeUuid(params.playerUuid);
    const link = await this.fetchLinkedRowByUuid(uuid);

    if (!link) {
      return {
        authorized: false,
        linked: false,
        linkStatus: 'unlinked',
        verificationStatus: 'not_linked',
        reason: 'NOT_LINKED',
        message: 'You must link your Minecraft account with Discord before joining.',
        playerUuid: uuid,
        playerUsername: null,
        discordId: null,
        discordUsername: null,
        inGuild: null,
        roleIds: [],
        lastVerifiedAt: null,
        liveChecked: false,
      };
    }

    if (link.link_status !== 'active') {
      return {
        authorized: false,
        linked: true,
        linkStatus: link.link_status,
        verificationStatus: 'blocked',
        reason: 'ACCOUNT_BLOCKED',
        message: 'Your linked account is currently blocked from joining this server.',
        playerUuid: link.player_uuid,
        playerUsername: link.player_username,
        discordId: link.discord_id,
        discordUsername: link.discord_username,
        inGuild: link.discord_in_guild === null ? null : Boolean(link.discord_in_guild),
        roleIds: parseRolesJson(link.discord_roles_json),
        lastVerifiedAt: link.last_verified_at,
        liveChecked: false,
      };
    }

    const policy = await this.resolvePolicy({
      guildId: params.guildId,
      requiredRoleIds: params.requiredRoleIds,
      roleMatchMode: params.roleMatchMode,
    });

    if (!policy.guildId) {
      return {
        authorized: false,
        linked: true,
        linkStatus: link.link_status,
        verificationStatus: 'service_unavailable',
        reason: 'GUILD_NOT_CONFIGURED',
        message: 'Authentication service is not configured yet. Please contact an administrator.',
        playerUuid: link.player_uuid,
        playerUsername: link.player_username,
        discordId: link.discord_id,
        discordUsername: link.discord_username,
        inGuild: null,
        roleIds: [],
        lastVerifiedAt: link.last_verified_at,
        liveChecked: false,
      };
    }

    try {
      const check = await this.requestBotMemberCheck(link.discord_id, policy.guildId);
      const now = new Date().toISOString();
      const evalResult = this.evaluateMembershipAndRoles(
        check.inGuild,
        check.roleIds,
        policy.requiredRoleIds,
        policy.roleMatchMode
      );

      await this.persistMemberVerification(link.link_id, link.user_id, {
        inGuild: check.inGuild,
        roleIds: check.roleIds,
        verificationStatus: evalResult.verificationStatus,
        verifiedAt: now,
        username: check.username,
        globalName: check.globalName,
        avatar: check.avatar,
      });

      if (!evalResult.authorized) {
        await this.activity.log({
          source: 'auth',
          level: 'info',
          eventType: 'join_denied_discord_auth',
          message: `Denied join for ${link.player_username} (${evalResult.reason})`,
          metadata: { playerUuid: link.player_uuid, discordId: link.discord_id, reason: evalResult.reason },
        });
      }

      return {
        authorized: evalResult.authorized,
        linked: true,
        linkStatus: link.link_status,
        verificationStatus: evalResult.verificationStatus,
        reason: evalResult.reason,
        message: evalResult.message,
        playerUuid: link.player_uuid,
        playerUsername: link.player_username,
        discordId: link.discord_id,
        discordUsername: check.username || link.discord_username,
        inGuild: check.inGuild,
        roleIds: check.roleIds,
        lastVerifiedAt: now,
        liveChecked: true,
      };
    } catch {
      return {
        authorized: false,
        linked: true,
        linkStatus: link.link_status,
        verificationStatus: 'service_unavailable',
        reason: 'SERVICE_UNAVAILABLE',
        message: 'Authentication service is temporarily unavailable. Please try again later.',
        playerUuid: link.player_uuid,
        playerUsername: link.player_username,
        discordId: link.discord_id,
        discordUsername: link.discord_username,
        inGuild: link.discord_in_guild === null ? null : Boolean(link.discord_in_guild),
        roleIds: parseRolesJson(link.discord_roles_json),
        lastVerifiedAt: link.last_verified_at,
        liveChecked: false,
      };
    }
  }

  async refreshUserVerification(userId: string): Promise<{
    refreshed: boolean;
    botOnline: boolean;
    verificationStatus: string;
    lastVerifiedAt: string | null;
    inGuild: boolean | null;
    roleIds: string[];
  }> {
    const link = await this.fetchLinkedRowByUserId(userId);
    if (!link) {
      return {
        refreshed: false,
        botOnline: this.hub.getHealth().botConnected,
        verificationStatus: 'not_linked',
        lastVerifiedAt: null,
        inGuild: null,
        roleIds: [],
      };
    }

    const policy = await this.resolvePolicy();
    if (!policy.guildId) {
      return {
        refreshed: false,
        botOnline: this.hub.getHealth().botConnected,
        verificationStatus: link.last_verification_status,
        lastVerifiedAt: link.last_verified_at,
        inGuild: link.discord_in_guild === null ? null : Boolean(link.discord_in_guild),
        roleIds: parseRolesJson(link.discord_roles_json),
      };
    }

    try {
      const check = await this.requestBotMemberCheck(link.discord_id, policy.guildId);
      const now = new Date().toISOString();
      const evalResult = this.evaluateMembershipAndRoles(
        check.inGuild,
        check.roleIds,
        policy.requiredRoleIds,
        policy.roleMatchMode
      );

      await this.persistMemberVerification(link.link_id, link.user_id, {
        inGuild: check.inGuild,
        roleIds: check.roleIds,
        verificationStatus: evalResult.verificationStatus,
        verifiedAt: now,
        username: check.username,
        globalName: check.globalName,
        avatar: check.avatar,
      });

      return {
        refreshed: true,
        botOnline: true,
        verificationStatus: evalResult.verificationStatus,
        lastVerifiedAt: now,
        inGuild: check.inGuild,
        roleIds: check.roleIds,
      };
    } catch {
      return {
        refreshed: false,
        botOnline: false,
        verificationStatus: link.last_verification_status,
        lastVerifiedAt: link.last_verified_at,
        inGuild: link.discord_in_guild === null ? null : Boolean(link.discord_in_guild),
        roleIds: parseRolesJson(link.discord_roles_json),
      };
    }
  }

  async handleBotMemberStateEvent(input: {
    discordId: string;
    guildId: string;
    inGuild: boolean;
    roleIds: string[];
    username?: string;
    globalName?: string | null;
    avatar?: string | null;
  }) {
    const policy = await this.resolvePolicy();
    if (policy.guildId && input.guildId !== policy.guildId) {
      return { updated: false, reason: 'different_guild' };
    }

    const link = await this.fetchLinkedRowByDiscordId(input.discordId);
    if (!link) {
      return { updated: false, reason: 'not_linked' };
    }

    const now = new Date().toISOString();
    const evalResult = this.evaluateMembershipAndRoles(
      input.inGuild,
      input.roleIds,
      policy.requiredRoleIds,
      policy.roleMatchMode
    );

    await this.persistMemberVerification(link.link_id, link.user_id, {
      inGuild: input.inGuild,
      roleIds: input.roleIds,
      verificationStatus: evalResult.verificationStatus,
      verifiedAt: now,
      username: input.username,
      globalName: input.globalName,
      avatar: input.avatar,
    });

    const payload = {
      playerUuid: link.player_uuid,
      playerUsername: link.player_username,
      discordId: link.discord_id,
      inGuild: input.inGuild,
      roleIds: input.roleIds,
      verificationStatus: evalResult.verificationStatus,
      authorized: link.link_status === 'active' && evalResult.authorized,
      reason: link.link_status !== 'active' ? 'ACCOUNT_BLOCKED' : evalResult.reason,
    };

    const delivered = this.hub.sendToPlugin('auth:member_updated', payload);
    if (delivered === 0) {
      this.enqueuePluginEvent('auth:member_updated', payload);
    }

    this.hub.sendToUser(link.user_id, 'user:verification_updated', {
      verificationStatus: evalResult.verificationStatus,
      lastVerifiedAt: now,
      inGuild: input.inGuild,
    });

    if (!evalResult.authorized) {
      await this.activity.log({
        source: 'discord',
        level: 'warn',
        eventType: 'discord_access_revoked',
        message: `Discord access status for ${link.player_username} changed to ${evalResult.verificationStatus}`,
        metadata: { playerUuid: link.player_uuid, discordId: link.discord_id, inGuild: input.inGuild },
      });
    }

    return { updated: true, ...payload };
  }

  private async persistMemberVerification(
    linkId: string,
    userId: string,
    data: {
      inGuild: boolean;
      roleIds: string[];
      verificationStatus: string;
      verifiedAt: string;
      username?: string;
      globalName?: string | null;
      avatar?: string | null;
    }
  ) {
    await this.db.execute(
      `UPDATE linked_accounts
       SET discord_in_guild = ?, discord_roles_json = ?, last_verification_status = ?, last_verified_at = ?
       WHERE id = ?`,
      [data.inGuild ? 1 : 0, JSON.stringify(data.roleIds), data.verificationStatus, data.verifiedAt, linkId]
    );

    if (data.username) {
      await this.db.execute(
        `UPDATE users
         SET discord_username = ?, discord_global_name = COALESCE(?, discord_global_name),
             discord_avatar = ?, updated_at = ?
         WHERE id = ?`,
        [data.username, data.globalName ?? null, data.avatar ?? null, data.verifiedAt, userId]
      );
    }
  }

  async fetchLinkedRowByUuid(uuid: string): Promise<LinkedUserRow | null> {
    return this.db.queryOne<LinkedUserRow>(
      `SELECT la.id AS link_id, la.user_id, la.player_uuid, p.username AS player_username,
              la.linked_via, la.verified_at, la.link_status, la.last_verification_status,
              la.last_verified_at, la.discord_in_guild, la.discord_roles_json,
              u.discord_id, u.discord_username, u.discord_global_name, u.discord_avatar
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       JOIN players p ON p.uuid = la.player_uuid
       WHERE la.player_uuid = ?`,
      [uuid]
    );
  }

  async fetchLinkedRowByUserId(userId: string): Promise<LinkedUserRow | null> {
    return this.db.queryOne<LinkedUserRow>(
      `SELECT la.id AS link_id, la.user_id, la.player_uuid, p.username AS player_username,
              la.linked_via, la.verified_at, la.link_status, la.last_verification_status,
              la.last_verified_at, la.discord_in_guild, la.discord_roles_json,
              u.discord_id, u.discord_username, u.discord_global_name, u.discord_avatar
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       JOIN players p ON p.uuid = la.player_uuid
       WHERE la.user_id = ?`,
      [userId]
    );
  }

  async fetchLinkedRowByDiscordId(discordId: string): Promise<LinkedUserRow | null> {
    return this.db.queryOne<LinkedUserRow>(
      `SELECT la.id AS link_id, la.user_id, la.player_uuid, p.username AS player_username,
              la.linked_via, la.verified_at, la.link_status, la.last_verification_status,
              la.last_verified_at, la.discord_in_guild, la.discord_roles_json,
              u.discord_id, u.discord_username, u.discord_global_name, u.discord_avatar
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       JOIN players p ON p.uuid = la.player_uuid
       WHERE u.discord_id = ?`,
      [discordId]
    );
  }
}

export function parseRolesJson(raw: string | null): string[] {
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter((x): x is string => typeof x === 'string') : [];
  } catch {
    return [];
  }
}
