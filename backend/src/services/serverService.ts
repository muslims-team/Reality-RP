import type { AppEnv } from '../config/env.js';
import type { Database } from '../db/client.js';
import { DEFAULT_BOT_CONFIG } from '../db/seed.js';
import type { BotConfig, ServerStatusRecord } from '../types/domain.js';
import type { RealtimeHub } from '../websocket/hub.js';
import type { ActivityService } from './activityService.js';

export interface HeartbeatInput {
  online: boolean;
  playersOnline: number;
  maxPlayers: number;
  version: string;
  software: string;
  motd?: string | null;
  tps?: number | null;
  uptimeSeconds: number;
  onlinePlayers?: Array<{ uuid: string; username: string; world?: string }>;
}

export class ServerService {
  constructor(
    private readonly db: Database,
    private readonly env: AppEnv,
    private readonly hub: RealtimeHub,
    private readonly activity: ActivityService
  ) {}

  async getStatus() {
    const row = await this.db.queryOne<ServerStatusRecord>('SELECT * FROM server_status WHERE id = ?', ['primary']);
    const onlinePlayers = await this.db.query<{
      uuid: string;
      username: string;
      last_world: string | null;
      current_session_start: string | null;
      discord_username: string | null;
      show_discord_on_profile: number | null;
    }>(
      `SELECT p.uuid, p.username, p.last_world, p.current_session_start,
              u.discord_username, u.show_discord_on_profile
       FROM players p
       LEFT JOIN linked_accounts la ON la.player_uuid = p.uuid
       LEFT JOIN users u ON u.id = la.user_id
       WHERE p.is_online = 1
       ORDER BY p.username ASC`
    );

    const totals = await this.db.queryOne<{
      total_players: number;
      total_playtime_seconds: number;
      total_kills: number;
      total_blocks_broken: number;
      total_blocks_placed: number;
    }>(
      `SELECT COUNT(*) AS total_players,
              COALESCE(SUM(total_playtime_seconds), 0) AS total_playtime_seconds,
              COALESCE(SUM(kills), 0) AS total_kills,
              COALESCE(SUM(blocks_broken), 0) AS total_blocks_broken,
              COALESCE(SUM(blocks_placed), 0) AS total_blocks_placed
       FROM players`
    );

    const isOnline = Boolean(row?.online);
    const livePlayerCount = isOnline ? Math.max(row?.players_online ?? 0, onlinePlayers.length) : 0;

    return {
      serverName: this.env.MC_SERVER_NAME,
      serverIp: this.env.MC_SERVER_IP,
      discordInviteUrl: this.env.DISCORD_INVITE_URL,
      online: isOnline,
      playersOnline: livePlayerCount,
      maxPlayers: row?.max_players ?? 20,
      version: row?.version ?? this.env.MC_SERVER_VERSION,
      software: row?.software ?? this.env.MC_SERVER_SOFTWARE,
      motd: row?.motd ?? `${this.env.MC_SERVER_NAME} — Survival SMP`,
      tps: isOnline ? (row?.tps ?? null) : null,
      uptimeSeconds: isOnline ? (row?.uptime_seconds ?? 0) : 0,
      startedAt: row?.started_at ?? null,
      lastHeartbeatAt: row?.last_heartbeat_at ?? null,
      updatedAt: row?.updated_at ?? new Date().toISOString(),
      onlinePlayersList: isOnline
        ? onlinePlayers.map((p) => ({
            uuid: p.uuid,
            username: p.username,
            world: p.last_world,
            sessionStartedAt: p.current_session_start,
            discordTag: p.show_discord_on_profile ? p.discord_username : null,
          }))
        : [],
      stats: {
        totalPlayers: Number(totals?.total_players ?? 0),
        totalPlaytimeSeconds: Number(totals?.total_playtime_seconds ?? 0),
        totalKills: Number(totals?.total_kills ?? 0),
        totalBlocksBroken: Number(totals?.total_blocks_broken ?? 0),
        totalBlocksPlaced: Number(totals?.total_blocks_placed ?? 0),
      },
    };
  }

  async recordHeartbeat(input: HeartbeatInput) {
    const now = new Date().toISOString();
    const prev = await this.db.queryOne<ServerStatusRecord>('SELECT * FROM server_status WHERE id = ?', ['primary']);
    const wasOnline = Boolean(prev?.online);
    const startedAt = input.online ? (prev?.started_at && wasOnline ? prev.started_at : now) : null;

    await this.db.execute(
      `UPDATE server_status
       SET online = ?, players_online = ?, max_players = ?, version = ?, software = ?,
           motd = ?, tps = ?, uptime_seconds = ?, started_at = ?, last_heartbeat_at = ?, updated_at = ?
       WHERE id = ?`,
      [
        input.online ? 1 : 0,
        input.online ? input.playersOnline : 0,
        input.maxPlayers,
        input.version,
        input.software,
        input.motd ?? prev?.motd ?? null,
        input.tps ?? null,
        input.online ? input.uptimeSeconds : 0,
        startedAt,
        now,
        now,
        'primary',
      ]
    );

    if (input.online && Array.isArray(input.onlinePlayers)) {
      // Reconcile any stale online flags against authoritative plugin player list
      const activeUuids = new Set(input.onlinePlayers.map((p) => p.uuid.toLowerCase()));
      const markedOnline = await this.db.query<{ uuid: string; current_session_start: string | null }>(
        'SELECT uuid, current_session_start FROM players WHERE is_online = 1'
      );
      for (const p of markedOnline) {
        if (!activeUuids.has(p.uuid.toLowerCase())) {
          await this.closePlayerSession(p.uuid, p.current_session_start, now, 'heartbeat_reconcile');
        }
      }
      for (const p of input.onlinePlayers) {
        const existing = await this.db.queryOne<{ uuid: string; is_online: number }>(
          'SELECT uuid, is_online FROM players WHERE uuid = ?',
          [p.uuid]
        );
        if (!existing) {
          await this.db.execute(
            `INSERT INTO players (uuid, username, first_join, last_seen, is_online, total_joins, current_session_start, last_world, updated_at)
             VALUES (?, ?, ?, ?, 1, 1, ?, ?, ?)`,
            [p.uuid, p.username, now, now, now, p.world ?? null, now]
          );
        } else if (!existing.is_online) {
          await this.db.execute(
            `UPDATE players SET username = ?, is_online = 1, last_seen = ?, current_session_start = ?, last_world = ?, updated_at = ? WHERE uuid = ?`,
            [p.username, now, now, p.world ?? null, now, p.uuid]
          );
        } else if (p.world) {
          await this.db.execute('UPDATE players SET username = ?, last_world = ?, updated_at = ? WHERE uuid = ?', [
            p.username,
            p.world,
            now,
            p.uuid,
          ]);
        }
      }
    }

    if (!wasOnline && input.online) {
      await this.activity.log({
        source: 'plugin',
        eventType: 'server_start',
        message: `Minecraft server came online (${input.software} ${input.version})`,
        broadcastPublic: true,
      });
      this.hub.sendToBot('mc:status', { online: true, version: input.version, maxPlayers: input.maxPlayers });
    } else if (wasOnline && !input.online) {
      await this.closeAllActiveSessions(now, 'server_stop');
      await this.activity.log({
        source: 'plugin',
        eventType: 'server_stop',
        message: 'Minecraft server went offline',
        broadcastPublic: true,
      });
      this.hub.sendToBot('mc:status', { online: false, version: input.version, maxPlayers: input.maxPlayers });
    }

    const status = await this.getStatus();
    this.hub.broadcastPublic('server:status', status);
    return status;
  }

  async markServerOffline(reason: 'server_stop' | 'heartbeat_timeout') {
    const now = new Date().toISOString();
    const prev = await this.db.queryOne<ServerStatusRecord>('SELECT * FROM server_status WHERE id = ?', ['primary']);
    if (!prev || !prev.online) return;

    await this.db.execute(
      `UPDATE server_status SET online = 0, players_online = 0, tps = NULL, uptime_seconds = 0, updated_at = ? WHERE id = ?`,
      [now, 'primary']
    );
    await this.closeAllActiveSessions(now, reason);

    await this.activity.log({
      source: reason === 'heartbeat_timeout' ? 'backend' : 'plugin',
      level: reason === 'heartbeat_timeout' ? 'warn' : 'info',
      eventType: 'server_stop',
      message:
        reason === 'heartbeat_timeout'
          ? 'Minecraft server marked offline after missed heartbeats'
          : 'Minecraft server stopped cleanly',
      broadcastPublic: true,
    });

    const status = await this.getStatus();
    this.hub.broadcastPublic('server:status', status);
    this.hub.sendToBot('mc:status', { online: false, reason, version: status.version, maxPlayers: status.maxPlayers });
  }

  async checkHeartbeatTimeout() {
    const row = await this.db.queryOne<ServerStatusRecord>('SELECT * FROM server_status WHERE id = ?', ['primary']);
    if (!row || !row.online || !row.last_heartbeat_at) return;
    const elapsedMs = Date.now() - new Date(row.last_heartbeat_at).getTime();
    if (elapsedMs > this.env.HEARTBEAT_TIMEOUT_SECONDS * 1000) {
      await this.markServerOffline('heartbeat_timeout');
    }
  }

  private async closePlayerSession(uuid: string, sessionStart: string | null, endedAt: string, reason: string) {
    let addedSeconds = 0;
    if (sessionStart) {
      addedSeconds = Math.max(0, Math.floor((new Date(endedAt).getTime() - new Date(sessionStart).getTime()) / 1000));
    }
    await this.db.execute(
      `UPDATE players
       SET is_online = 0,
           last_seen = ?,
           total_playtime_seconds = total_playtime_seconds + ?,
           current_session_start = NULL,
           updated_at = ?
       WHERE uuid = ?`,
      [endedAt, addedSeconds, endedAt, uuid]
    );
    await this.db.execute(
      `UPDATE playtime_sessions
       SET ended_at = ?, duration_seconds = ?, end_reason = ?
       WHERE player_uuid = ? AND ended_at IS NULL`,
      [endedAt, addedSeconds, reason, uuid]
    );
  }

  private async closeAllActiveSessions(endedAt: string, reason: string) {
    const activePlayers = await this.db.query<{ uuid: string; current_session_start: string | null }>(
      'SELECT uuid, current_session_start FROM players WHERE is_online = 1'
    );
    for (const p of activePlayers) {
      await this.closePlayerSession(p.uuid, p.current_session_start, endedAt, reason);
    }
  }

  async getBotConfig(): Promise<BotConfig> {
    const row = await this.db.queryOne<{ value_json: string }>('SELECT value_json FROM bot_config WHERE key = ?', [
      'discord_settings',
    ]);
    if (!row) return DEFAULT_BOT_CONFIG;
    try {
      return { ...DEFAULT_BOT_CONFIG, ...(JSON.parse(row.value_json) as Partial<BotConfig>) };
    } catch {
      return DEFAULT_BOT_CONFIG;
    }
  }

  async updateBotConfig(patch: Partial<BotConfig>): Promise<BotConfig> {
    const current = await this.getBotConfig();
    const next: BotConfig = { ...current, ...patch };
    const now = new Date().toISOString();
    await this.db.execute(
      `INSERT INTO bot_config (key, value_json, updated_at) VALUES (?, ?, ?)
       ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json, updated_at = excluded.updated_at`,
      ['discord_settings', JSON.stringify(next), now]
    );
    this.hub.sendToBot('bot:config_updated', next);
    return next;
  }
}
