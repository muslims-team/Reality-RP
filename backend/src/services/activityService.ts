import crypto from 'node:crypto';
import type { Database } from '../db/client.js';
import type { ActivityLogRecord } from '../types/domain.js';
import type { RealtimeHub } from '../websocket/hub.js';

export interface LogActivityInput {
  source: ActivityLogRecord['source'];
  level?: ActivityLogRecord['level'];
  eventType: string;
  message: string;
  metadata?: Record<string, unknown>;
  actorId?: string | null;
  broadcastPublic?: boolean;
  broadcastBot?: boolean;
}

export class ActivityService {
  constructor(
    private readonly db: Database,
    private readonly hub: RealtimeHub
  ) {}

  async log(input: LogActivityInput): Promise<ActivityLogRecord> {
    const record: ActivityLogRecord = {
      id: crypto.randomUUID(),
      source: input.source,
      level: input.level ?? 'info',
      event_type: input.eventType,
      message: input.message,
      metadata_json: input.metadata ? JSON.stringify(input.metadata) : null,
      actor_id: input.actorId ?? null,
      created_at: new Date().toISOString(),
    };

    await this.db.execute(
      `INSERT INTO activity_logs (id, source, level, event_type, message, metadata_json, actor_id, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        record.id,
        record.source,
        record.level,
        record.event_type,
        record.message,
        record.metadata_json,
        record.actor_id,
        record.created_at,
      ]
    );

    if (input.broadcastPublic) {
      this.hub.broadcastPublic('activity:new', {
        id: record.id,
        source: record.source,
        eventType: record.event_type,
        message: record.message,
        createdAt: record.created_at,
      });
    }

    if (input.broadcastBot && record.level !== 'info') {
      this.hub.sendToBot('admin:log', {
        id: record.id,
        source: record.source,
        level: record.level,
        eventType: record.event_type,
        message: record.message,
        createdAt: record.created_at,
      });
    }

    return record;
  }

  async listLogs(opts: { level?: string; source?: string; limit?: number; offset?: number }) {
    const clauses: string[] = [];
    const params: unknown[] = [];

    if (opts.level && opts.level !== 'all') {
      clauses.push('level = ?');
      params.push(opts.level);
    }
    if (opts.source && opts.source !== 'all') {
      clauses.push('source = ?');
      params.push(opts.source);
    }

    const where = clauses.length > 0 ? `WHERE ${clauses.join(' AND ')}` : '';
    const limit = Math.min(Math.max(opts.limit ?? 50, 1), 200);
    const offset = Math.max(opts.offset ?? 0, 0);

    const rows = await this.db.query<ActivityLogRecord>(
      `SELECT * FROM activity_logs ${where} ORDER BY created_at DESC LIMIT ? OFFSET ?`,
      [...params, limit, offset]
    );
    return rows.map((r) => ({
      id: r.id,
      source: r.source,
      level: r.level,
      eventType: r.event_type,
      message: r.message,
      metadata: r.metadata_json ? safeParseJson(r.metadata_json) : null,
      actorId: r.actor_id,
      createdAt: r.created_at,
    }));
  }

  async listPublicFeed(limit = 15) {
    const safeLimit = Math.min(Math.max(limit, 1), 50);
    const rows = await this.db.query<ActivityLogRecord>(
      `SELECT id, source, event_type, message, created_at
       FROM activity_logs
       WHERE level = 'info' AND event_type IN ('player_join', 'player_leave', 'server_start', 'server_stop', 'news_published')
       ORDER BY created_at DESC
       LIMIT ?`,
      [safeLimit]
    );
    return rows.map((r) => ({
      id: r.id,
      source: r.source,
      eventType: r.event_type,
      message: r.message,
      createdAt: r.created_at,
    }));
  }
}

function safeParseJson(raw: string): unknown {
  try {
    return JSON.parse(raw);
  } catch {
    return null;
  }
}
