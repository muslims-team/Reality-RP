import crypto from 'node:crypto';
import type { Database } from '../db/client.js';
import type { PlayerRecord } from '../types/domain.js';
import { isUuidLike, normalizeUuid } from '../utils/crypto.js';
import { ForbiddenError, NotFoundError } from '../utils/errors.js';
import type { RealtimeHub } from '../websocket/hub.js';
import type { ActivityService } from './activityService.js';

export type LeaderboardMetric = 'playtime' | 'kills' | 'mob_kills' | 'blocks_broken' | 'blocks_placed' | 'joins';

const SORT_COLUMN_MAP: Record<LeaderboardMetric, string> = {
  playtime: 'p.total_playtime_seconds',
  kills: 'p.kills',
  mob_kills: 'p.mob_kills',
  blocks_broken: 'p.blocks_broken',
  blocks_placed: 'p.blocks_placed',
  joins: 'p.total_joins',
};

export interface PlayerStatDelta {
  kills?: number;
  deaths?: number;
  blocksBroken?: number;
  blocksPlaced?: number;
  mobKills?: number;
  playtimeSeconds?: number;
}

export class PlayerService {
  constructor(
    private readonly db: Database,
    private readonly hub: RealtimeHub,
    private readonly activity: ActivityService
  ) {}

  async handleJoin(input: {
    uuid: string;
    username: string;
    world?: string | null;
    playersOnline?: number;
    maxPlayers?: number;
  }) {
    const uuid = normalizeUuid(input.uuid);
    const now = new Date().toISOString();

    await this.db.transaction(async (tx) => {
      const existing = await tx.queryOne<PlayerRecord>('SELECT * FROM players WHERE uuid = ?', [uuid]);
      if (!existing) {
        await tx.execute(
          `INSERT INTO players (
            uuid, username, first_join, last_seen, is_online, total_playtime_seconds,
            total_joins, current_session_start, last_world, updated_at
          ) VALUES (?, ?, ?, ?, 1, 0, 1, ?, ?, ?)`,
          [uuid, input.username, now, now, now, input.world ?? null, now]
        );
      } else {
        // Close any orphaned active session if server crashed previously
        await tx.execute(
          `UPDATE playtime_sessions SET ended_at = ?, end_reason = 'interrupted'
           WHERE player_uuid = ? AND ended_at IS NULL`,
          [now, uuid]
        );
        await tx.execute(
          `UPDATE players
           SET username = ?, last_seen = ?, is_online = 1, total_joins = total_joins + 1,
               current_session_start = ?, last_world = ?, updated_at = ?
           WHERE uuid = ?`,
          [input.username, now, now, input.world ?? existing.last_world, now, uuid]
        );
      }

      await tx.execute(
        `INSERT INTO playtime_sessions (id, player_uuid, started_at, ended_at, duration_seconds, end_reason)
         VALUES (?, ?, ?, NULL, 0, 'active')`,
        [crypto.randomUUID(), uuid, now]
      );

      if (input.playersOnline !== undefined) {
        await tx.execute(
          `UPDATE server_status SET online = 1, players_online = ?, max_players = COALESCE(?, max_players), last_heartbeat_at = ?, updated_at = ? WHERE id = 'primary'`,
          [input.playersOnline, input.maxPlayers ?? null, now, now]
        );
      }
    });

    const link = await this.getLinkSummaryByUuid(uuid);
    const payload = {
      uuid,
      username: input.username,
      world: input.world ?? null,
      linkedDiscord: link?.discordUsername ?? null,
      joinedAt: now,
    };

    await this.activity.log({
      source: 'plugin',
      eventType: 'player_join',
      message: `${input.username} joined the server`,
      metadata: { uuid, world: input.world ?? null },
      broadcastPublic: true,
    });

    this.hub.broadcastPublic('player:join', payload);
    this.hub.sendToBot('mc:join', payload);
    return payload;
  }

  async handleLeave(input: {
    uuid: string;
    username: string;
    sessionDurationSeconds?: number;
    statsDelta?: PlayerStatDelta;
    world?: string | null;
    playersOnline?: number;
  }) {
    const uuid = normalizeUuid(input.uuid);
    const now = new Date().toISOString();
    let sessionSeconds = 0;

    await this.db.transaction(async (tx) => {
      const existing = await tx.queryOne<PlayerRecord>('SELECT * FROM players WHERE uuid = ?', [uuid]);
      if (existing) {
        const computed = existing.current_session_start
          ? Math.max(0, Math.floor((Date.now() - new Date(existing.current_session_start).getTime()) / 1000))
          : 0;
        sessionSeconds =
          input.sessionDurationSeconds !== undefined
            ? Math.max(0, Math.floor(input.sessionDurationSeconds))
            : computed;

        const d = input.statsDelta ?? {};
        await tx.execute(
          `UPDATE players
           SET username = ?, last_seen = ?, is_online = 0,
               total_playtime_seconds = total_playtime_seconds + ?,
               kills = kills + ?, deaths = deaths + ?,
               blocks_broken = blocks_broken + ?, blocks_placed = blocks_placed + ?,
               mob_kills = mob_kills + ?, current_session_start = NULL,
               last_world = COALESCE(?, last_world), updated_at = ?
           WHERE uuid = ?`,
          [
            input.username,
            now,
            sessionSeconds,
            d.kills ?? 0,
            d.deaths ?? 0,
            d.blocksBroken ?? 0,
            d.blocksPlaced ?? 0,
            d.mobKills ?? 0,
            input.world ?? null,
            now,
            uuid,
          ]
        );

        await tx.execute(
          `UPDATE playtime_sessions
           SET ended_at = ?, duration_seconds = ?, end_reason = 'quit'
           WHERE player_uuid = ? AND ended_at IS NULL`,
          [now, sessionSeconds, uuid]
        );
      }

      if (input.playersOnline !== undefined) {
        await tx.execute(
          `UPDATE server_status SET players_online = ?, last_heartbeat_at = ?, updated_at = ? WHERE id = 'primary'`,
          [input.playersOnline, now, now]
        );
      }
    });

    const link = await this.getLinkSummaryByUuid(uuid);
    const payload = {
      uuid,
      username: input.username,
      sessionDurationSeconds: sessionSeconds,
      linkedDiscord: link?.discordUsername ?? null,
      leftAt: now,
    };

    await this.activity.log({
      source: 'plugin',
      eventType: 'player_leave',
      message: `${input.username} left the server`,
      metadata: { uuid, sessionDurationSeconds: sessionSeconds },
      broadcastPublic: true,
    });

    this.hub.broadcastPublic('player:leave', payload);
    this.hub.sendToBot('mc:leave', payload);
    return payload;
  }

  async syncStatsBatch(
    entries: Array<{ uuid: string; username: string; world?: string | null; statsDelta: PlayerStatDelta }>
  ) {
    const now = new Date().toISOString();
    await this.db.transaction(async (tx) => {
      for (const entry of entries) {
        const uuid = normalizeUuid(entry.uuid);
        const d = entry.statsDelta;
        const existing = await tx.queryOne<{ uuid: string }>('SELECT uuid FROM players WHERE uuid = ?', [uuid]);
        if (!existing) {
          await tx.execute(
            `INSERT INTO players (
              uuid, username, first_join, last_seen, is_online, total_playtime_seconds,
              total_joins, kills, deaths, blocks_broken, blocks_placed, mob_kills, last_world, updated_at
            ) VALUES (?, ?, ?, ?, 1, ?, 1, ?, ?, ?, ?, ?, ?, ?)`,
            [
              uuid,
              entry.username,
              now,
              now,
              d.playtimeSeconds ?? 0,
              d.kills ?? 0,
              d.deaths ?? 0,
              d.blocksBroken ?? 0,
              d.blocksPlaced ?? 0,
              d.mobKills ?? 0,
              entry.world ?? null,
              now,
            ]
          );
        } else {
          await tx.execute(
            `UPDATE players
             SET username = ?,
                 last_seen = ?,
                 total_playtime_seconds = total_playtime_seconds + ?,
                 kills = kills + ?,
                 deaths = deaths + ?,
                 blocks_broken = blocks_broken + ?,
                 blocks_placed = blocks_placed + ?,
                 mob_kills = mob_kills + ?,
                 last_world = COALESCE(?, last_world),
                 updated_at = ?
             WHERE uuid = ?`,
            [
              entry.username,
              now,
              d.playtimeSeconds ?? 0,
              d.kills ?? 0,
              d.deaths ?? 0,
              d.blocksBroken ?? 0,
              d.blocksPlaced ?? 0,
              d.mobKills ?? 0,
              entry.world ?? null,
              now,
              uuid,
            ]
          );
        }
      }
    });
    return { synced: entries.length };
  }

  async getLeaderboard(opts: { sortBy?: LeaderboardMetric; search?: string; limit?: number; offset?: number }) {
    const metric: LeaderboardMetric = opts.sortBy && opts.sortBy in SORT_COLUMN_MAP ? opts.sortBy : 'playtime';
    const orderColumn = SORT_COLUMN_MAP[metric];
    const limit = Math.min(Math.max(opts.limit ?? 25, 1), 100);
    const offset = Math.max(opts.offset ?? 0, 0);

    const params: unknown[] = [];
    const clauses: string[] = ['(u.id IS NULL OR u.show_profile_public = 1)'];

    if (opts.search && opts.search.trim().length > 0) {
      clauses.push('LOWER(p.username) LIKE LOWER(?)');
      params.push(`%${opts.search.trim()}%`);
    }

    const where = `WHERE ${clauses.join(' AND ')}`;

    const totalRow = await this.db.queryOne<{ total: number }>(
      `SELECT COUNT(*) AS total
       FROM players p
       LEFT JOIN linked_accounts la ON la.player_uuid = p.uuid
       LEFT JOIN users u ON u.id = la.user_id
       ${where}`,
      params
    );

    const rows = await this.db.query<
      PlayerRecord & {
        discord_username: string | null;
        show_discord_on_profile: number | null;
      }
    >(
      `SELECT p.*, u.discord_username, u.show_discord_on_profile
       FROM players p
       LEFT JOIN linked_accounts la ON la.player_uuid = p.uuid
       LEFT JOIN users u ON u.id = la.user_id
       ${where}
       ORDER BY ${orderColumn} DESC, p.total_playtime_seconds DESC, p.username ASC
       LIMIT ? OFFSET ?`,
      [...params, limit, offset]
    );

    return {
      metric,
      total: Number(totalRow?.total ?? 0),
      players: rows.map((row, idx) => ({
        rank: offset + idx + 1,
        ...formatPublicPlayer(row),
        discordLinked: Boolean(row.discord_username),
        discordTag: row.show_discord_on_profile ? row.discord_username : null,
      })),
    };
  }

  async getProfile(identifier: string, requesterUserId?: string, isAdmin = false) {
    const clean = identifier.trim();
    const row = isUuidLike(clean)
      ? await this.db.queryOne<PlayerRecord>('SELECT * FROM players WHERE uuid = ?', [normalizeUuid(clean)])
      : await this.db.queryOne<PlayerRecord>('SELECT * FROM players WHERE LOWER(username) = LOWER(?)', [clean]);

    if (!row) {
      throw new NotFoundError(`Player "${identifier}" not found`);
    }

    const link = await this.db.queryOne<{
      user_id: string;
      discord_id: string;
      discord_username: string;
      discord_global_name: string | null;
      discord_avatar: string | null;
      show_profile_public: number;
      show_discord_on_profile: number;
      verified_at: string;
    }>(
      `SELECT la.user_id, la.verified_at, u.discord_id, u.discord_username, u.discord_global_name,
              u.discord_avatar, u.show_profile_public, u.show_discord_on_profile
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       WHERE la.player_uuid = ?`,
      [row.uuid]
    );

    if (link && link.show_profile_public === 0 && !isAdmin && link.user_id !== requesterUserId) {
      throw new ForbiddenError('This player profile is set to private', 'PROFILE_PRIVATE');
    }

    const rankRow = await this.db.queryOne<{ ahead: number }>(
      'SELECT COUNT(*) AS ahead FROM players WHERE total_playtime_seconds > ?',
      [row.total_playtime_seconds]
    );

    const sessions = await this.db.query<{
      id: string;
      started_at: string;
      ended_at: string | null;
      duration_seconds: number;
      end_reason: string;
    }>(
      `SELECT id, started_at, ended_at, duration_seconds, end_reason
       FROM playtime_sessions
       WHERE player_uuid = ?
       ORDER BY started_at DESC
       LIMIT 10`,
      [row.uuid]
    );

    const showDiscord = Boolean(link && (link.show_discord_on_profile === 1 || isAdmin || link.user_id === requesterUserId));

    return {
      ...formatPublicPlayer(row),
      leaderboardPosition: Number(rankRow?.ahead ?? 0) + 1,
      linkedAccount: link
        ? {
            isLinked: true,
            verifiedAt: link.verified_at,
            discord: showDiscord
              ? {
                  id: link.discord_id,
                  username: link.discord_username,
                  globalName: link.discord_global_name,
                  avatar: link.discord_avatar,
                }
              : null,
          }
        : { isLinked: false, verifiedAt: null, discord: null },
      recentSessions: sessions.map((s) => ({
        id: s.id,
        startedAt: s.started_at,
        endedAt: s.ended_at,
        durationSeconds: s.duration_seconds,
        endReason: s.end_reason,
      })),
    };
  }

  async getByDiscordId(discordId: string) {
    const row = await this.db.queryOne<PlayerRecord>(
      `SELECT p.*
       FROM players p
       JOIN linked_accounts la ON la.player_uuid = p.uuid
       JOIN users u ON u.id = la.user_id
       WHERE u.discord_id = ?`,
      [discordId]
    );
    return row ? formatPublicPlayer(row) : null;
  }

  private async getLinkSummaryByUuid(uuid: string) {
    return this.db.queryOne<{ discordUsername: string; discordId: string }>(
      `SELECT u.discord_username AS discordUsername, u.discord_id AS discordId
       FROM linked_accounts la
       JOIN users u ON u.id = la.user_id
       WHERE la.player_uuid = ?`,
      [uuid]
    );
  }
}

export function formatPublicPlayer(row: PlayerRecord) {
  const liveBonus =
    row.is_online && row.current_session_start
      ? Math.max(0, Math.floor((Date.now() - new Date(row.current_session_start).getTime()) / 1000))
      : 0;
  return {
    uuid: row.uuid,
    username: row.username,
    firstJoin: row.first_join,
    lastSeen: row.last_seen,
    isOnline: Boolean(row.is_online),
    totalPlaytimeSeconds: Number(row.total_playtime_seconds) + liveBonus,
    storedPlaytimeSeconds: Number(row.total_playtime_seconds),
    totalJoins: Number(row.total_joins),
    kills: Number(row.kills),
    deaths: Number(row.deaths),
    kdRatio: row.deaths > 0 ? Number((row.kills / row.deaths).toFixed(2)) : row.kills,
    blocksBroken: Number(row.blocks_broken),
    blocksPlaced: Number(row.blocks_placed),
    mobKills: Number(row.mob_kills),
    lastWorld: row.last_world,
    currentSessionStart: row.current_session_start,
  };
}
