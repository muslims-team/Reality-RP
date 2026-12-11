import crypto from 'node:crypto';
import type { Database } from '../db/client.js';
import type { AnnouncementCategory, AnnouncementRecord } from '../types/domain.js';
import { slugify } from '../utils/crypto.js';
import { NotFoundError } from '../utils/errors.js';
import type { RealtimeHub } from '../websocket/hub.js';
import type { ActivityService } from './activityService.js';

export interface CreateAnnouncementInput {
  title: string;
  summary: string;
  content: string;
  category: AnnouncementCategory;
  isPinned?: boolean;
  isPublished?: boolean;
  eventStartAt?: string | null;
  eventEndAt?: string | null;
}

export class NewsService {
  constructor(
    private readonly db: Database,
    private readonly hub: RealtimeHub,
    private readonly activity: ActivityService
  ) {}

  async list(opts: { category?: string; includeDrafts?: boolean; limit?: number; offset?: number }) {
    const clauses: string[] = [];
    const params: unknown[] = [];

    if (!opts.includeDrafts) {
      clauses.push('is_published = 1');
    }
    if (opts.category && opts.category !== 'all') {
      clauses.push('category = ?');
      params.push(opts.category);
    }

    const where = clauses.length > 0 ? `WHERE ${clauses.join(' AND ')}` : '';
    const limit = Math.min(Math.max(opts.limit ?? 20, 1), 100);
    const offset = Math.max(opts.offset ?? 0, 0);

    const rows = await this.db.query<AnnouncementRecord>(
      `SELECT * FROM announcements ${where}
       ORDER BY is_pinned DESC, created_at DESC
       LIMIT ? OFFSET ?`,
      [...params, limit, offset]
    );
    return rows.map(formatAnnouncement);
  }

  async getBySlugOrId(identifier: string, includeDrafts = false) {
    const row = await this.db.queryOne<AnnouncementRecord>(
      `SELECT * FROM announcements WHERE (slug = ? OR id = ?) ${includeDrafts ? '' : 'AND is_published = 1'}`,
      [identifier, identifier]
    );
    if (!row) throw new NotFoundError('Announcement not found');
    return formatAnnouncement(row);
  }

  async create(input: CreateAnnouncementInput, author: { id: string; name: string }) {
    const now = new Date().toISOString();
    const id = crypto.randomUUID();
    const baseSlug = slugify(input.title);
    const existingSlug = await this.db.queryOne<{ id: string }>('SELECT id FROM announcements WHERE slug = ?', [
      baseSlug,
    ]);
    const slug = existingSlug ? `${baseSlug}-${id.slice(0, 6)}` : baseSlug;

    await this.db.execute(
      `INSERT INTO announcements (
        id, slug, title, summary, content, category, is_pinned, is_published,
        event_start_at, event_end_at, author_id, author_name, created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        id,
        slug,
        input.title,
        input.summary,
        input.content,
        input.category,
        input.isPinned ? 1 : 0,
        input.isPublished === false ? 0 : 1,
        input.eventStartAt ?? null,
        input.eventEndAt ?? null,
        author.id,
        author.name,
        now,
        now,
      ]
    );

    const created = await this.getBySlugOrId(id, true);
    if (created.isPublished) {
      this.hub.broadcastPublic('news:published', created);
      this.hub.sendToBot('news:published', created);
      await this.activity.log({
        source: 'admin',
        eventType: 'news_published',
        message: `Published ${created.category}: ${created.title}`,
        actorId: author.id,
        broadcastPublic: true,
      });
    }
    return created;
  }

  async update(id: string, patch: Partial<CreateAnnouncementInput>, actorId: string) {
    const existing = await this.db.queryOne<AnnouncementRecord>('SELECT * FROM announcements WHERE id = ?', [id]);
    if (!existing) throw new NotFoundError('Announcement not found');

    const now = new Date().toISOString();
    await this.db.execute(
      `UPDATE announcements
       SET title = ?, summary = ?, content = ?, category = ?, is_pinned = ?, is_published = ?,
           event_start_at = ?, event_end_at = ?, updated_at = ?
       WHERE id = ?`,
      [
        patch.title ?? existing.title,
        patch.summary ?? existing.summary,
        patch.content ?? existing.content,
        patch.category ?? existing.category,
        patch.isPinned !== undefined ? (patch.isPinned ? 1 : 0) : existing.is_pinned,
        patch.isPublished !== undefined ? (patch.isPublished ? 1 : 0) : existing.is_published,
        patch.eventStartAt !== undefined ? patch.eventStartAt : existing.event_start_at,
        patch.eventEndAt !== undefined ? patch.eventEndAt : existing.event_end_at,
        now,
        id,
      ]
    );

    const updated = await this.getBySlugOrId(id, true);
    await this.activity.log({
      source: 'admin',
      eventType: 'news_updated',
      message: `Updated post: ${updated.title}`,
      actorId,
    });
    if (!existing.is_published && updated.isPublished) {
      this.hub.broadcastPublic('news:published', updated);
      this.hub.sendToBot('news:published', updated);
    }
    return updated;
  }

  async remove(id: string, actorId: string) {
    const existing = await this.db.queryOne<AnnouncementRecord>('SELECT id, title FROM announcements WHERE id = ?', [id]);
    if (!existing) throw new NotFoundError('Announcement not found');
    await this.db.execute('DELETE FROM announcements WHERE id = ?', [id]);
    await this.activity.log({
      source: 'admin',
      eventType: 'news_deleted',
      message: `Deleted post: ${existing.title}`,
      actorId,
    });
  }
}

function formatAnnouncement(row: AnnouncementRecord) {
  return {
    id: row.id,
    slug: row.slug,
    title: row.title,
    summary: row.summary,
    content: row.content,
    category: row.category,
    isPinned: Boolean(row.is_pinned),
    isPublished: Boolean(row.is_published),
    eventStartAt: row.event_start_at,
    eventEndAt: row.event_end_at,
    authorName: row.author_name,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}
