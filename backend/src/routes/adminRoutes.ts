import { Router } from 'express';
import { z } from 'zod';
import type { Database } from '../db/client.js';
import { validateBody } from '../middleware/validate.js';
import { sanitizeUser } from '../services/authService.js';
import type { ActivityService } from '../services/activityService.js';
import type { LinkService } from '../services/linkService.js';
import type { NewsService } from '../services/newsService.js';
import type { ServerService } from '../services/serverService.js';
import type { UserRecord } from '../types/domain.js';
import { BadRequestError, NotFoundError } from '../utils/errors.js';
import type { RealtimeHub } from '../websocket/hub.js';

const createNewsSchema = z.object({
  title: z.string().trim().min(3).max(160),
  summary: z.string().trim().min(5).max(400),
  content: z.string().trim().min(10).max(20000),
  category: z.enum(['announcement', 'update', 'event', 'maintenance']),
  isPinned: z.boolean().optional(),
  isPublished: z.boolean().optional(),
  eventStartAt: z.string().datetime().nullable().optional(),
  eventEndAt: z.string().datetime().nullable().optional(),
});

const updateNewsSchema = createNewsSchema.partial();

const botConfigSchema = z.object({
  chatChannelId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  logsChannelId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  statusChannelId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  announcementsChannelId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  adminLogChannelId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  linkedRoleId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  discordGuildId: z.string().regex(/^\d{17,22}$/).nullable().optional(),
  requiredRoleIds: z.array(z.string().regex(/^\d{17,22}$/)).max(50).optional(),
  roleMatchMode: z.enum(['any', 'all']).optional(),
  relayChat: z.boolean().optional(),
  relayJoinsLeaves: z.boolean().optional(),
  relayStatusChanges: z.boolean().optional(),
  requireLinkForDiscordChat: z.boolean().optional(),
});

const roleSchema = z.object({
  role: z.enum(['user', 'moderator', 'admin']),
});

export function createAdminRoutes(deps: {
  db: Database;
  hub: RealtimeHub;
  serverService: ServerService;
  newsService: NewsService;
  linkService: LinkService;
  activityService: ActivityService;
  requireUser: import('express').RequestHandler;
  requireAdmin: import('express').RequestHandler;
  adminLimiter: import('express').RequestHandler;
}) {
  const router = Router();
  router.use(deps.requireUser, deps.requireAdmin, deps.adminLimiter);

  router.get('/overview', async (_req, res, next) => {
    try {
      const dbOk = await deps.db.healthCheck();
      const serverStatus = await deps.serverService.getStatus();
      const wsHealth = deps.hub.getHealth();
      const botConfig = await deps.serverService.getBotConfig();

      const counts = await deps.db.queryOne<{
        users: number;
        players: number;
        links: number;
        announcements: number;
        errors_24h: number;
      }>(
        `SELECT
          (SELECT COUNT(*) FROM users) AS users,
          (SELECT COUNT(*) FROM players) AS players,
          (SELECT COUNT(*) FROM linked_accounts) AS links,
          (SELECT COUNT(*) FROM announcements) AS announcements,
          (SELECT COUNT(*) FROM activity_logs WHERE level = 'error' AND created_at >= ?) AS errors_24h`,
        [new Date(Date.now() - 24 * 60 * 60 * 1000).toISOString()]
      );

      res.json({
        integrations: {
          database: { healthy: dbOk },
          minecraft: {
            serverOnline: serverStatus.online,
            wsConnected: wsHealth.pluginConnected,
            lastHeartbeatAt: serverStatus.lastHeartbeatAt,
            lastWsSeenAt: wsHealth.pluginLastSeenAt,
            version: serverStatus.version,
          },
          discord: {
            wsConnected: wsHealth.botConnected,
            lastSeenAt: wsHealth.botLastSeenAt,
            config: botConfig,
          },
        },
        counts: {
          users: Number(counts?.users ?? 0),
          players: Number(counts?.players ?? 0),
          links: Number(counts?.links ?? 0),
          announcements: Number(counts?.announcements ?? 0),
          errors24h: Number(counts?.errors_24h ?? 0),
        },
        serverStatus,
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/news', async (_req, res, next) => {
    try {
      const posts = await deps.newsService.list({ includeDrafts: true, limit: 100 });
      res.json({ posts });
    } catch (err) {
      next(err);
    }
  });

  router.post('/news', validateBody(createNewsSchema), async (req, res, next) => {
    try {
      const post = await deps.newsService.create(req.body, {
        id: req.user!.id,
        name: req.user!.discord_global_name || req.user!.discord_username,
      });
      res.status(201).json({ post });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/news/:id', validateBody(updateNewsSchema), async (req, res, next) => {
    try {
      const post = await deps.newsService.update(req.params.id, req.body, req.user!.id);
      res.json({ post });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/news/:id', async (req, res, next) => {
    try {
      await deps.newsService.remove(req.params.id, req.user!.id);
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/links', async (req, res, next) => {
    try {
      const search = typeof req.query.search === 'string' ? req.query.search : undefined;
      const links = await deps.linkService.adminListLinks(search);
      res.json({ links });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/links/:id', async (req, res, next) => {
    try {
      await deps.linkService.adminRevokeLink(req.params.id, req.user!.id);
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/logs', async (req, res, next) => {
    try {
      const level = typeof req.query.level === 'string' ? req.query.level : undefined;
      const source = typeof req.query.source === 'string' ? req.query.source : undefined;
      const limit = req.query.limit ? Number(req.query.limit) : 60;
      const logs = await deps.activityService.listLogs({ level, source, limit });
      res.json({ logs });
    } catch (err) {
      next(err);
    }
  });

  router.get('/bot-config', async (_req, res, next) => {
    try {
      const config = await deps.serverService.getBotConfig();
      res.json({ config });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/bot-config', validateBody(botConfigSchema), async (req, res, next) => {
    try {
      const config = await deps.serverService.updateBotConfig(req.body);
      await deps.activityService.log({
        source: 'admin',
        eventType: 'bot_config_updated',
        message: 'Updated Discord bot integration configuration',
        actorId: req.user!.id,
      });
      res.json({ config });
    } catch (err) {
      next(err);
    }
  });

  router.get('/users', async (_req, res, next) => {
    try {
      const users = await deps.db.query<UserRecord>('SELECT * FROM users ORDER BY created_at DESC LIMIT 100');
      res.json({ users: users.map(sanitizeUser) });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/users/:id/role', validateBody(roleSchema), async (req, res, next) => {
    try {
      if (req.params.id === req.user!.id && req.body.role !== 'admin') {
        throw new BadRequestError('You cannot remove your own admin role');
      }
      const existing = await deps.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [req.params.id]);
      if (!existing) throw new NotFoundError('User not found');

      await deps.db.execute('UPDATE users SET role = ?, updated_at = ? WHERE id = ?', [
        req.body.role,
        new Date().toISOString(),
        req.params.id,
      ]);
      await deps.activityService.log({
        source: 'admin',
        eventType: 'role_changed',
        message: `Changed role for ${existing.discord_username} to ${req.body.role}`,
        actorId: req.user!.id,
      });
      const updated = (await deps.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [req.params.id]))!;
      res.json({ user: sanitizeUser(updated) });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
