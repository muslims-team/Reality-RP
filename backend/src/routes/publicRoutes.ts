import { Router } from 'express';
import jwt from 'jsonwebtoken';
import { z } from 'zod';
import type { AppEnv } from '../config/env.js';
import type { Database } from '../db/client.js';
import { validateQuery } from '../middleware/validate.js';
import type { ActivityService } from '../services/activityService.js';
import type { NewsService } from '../services/newsService.js';
import type { LeaderboardMetric, PlayerService } from '../services/playerService.js';
import type { ServerService } from '../services/serverService.js';
import type { UserRecord } from '../types/domain.js';

const leaderboardQuerySchema = z.object({
  sortBy: z.enum(['playtime', 'kills', 'mob_kills', 'blocks_broken', 'blocks_placed', 'joins']).optional(),
  search: z.string().max(32).optional(),
  limit: z.coerce.number().int().min(1).max(100).optional(),
  offset: z.coerce.number().int().min(0).max(5000).optional(),
});

const newsQuerySchema = z.object({
  category: z.enum(['all', 'announcement', 'update', 'event', 'maintenance']).optional(),
  limit: z.coerce.number().int().min(1).max(50).optional(),
  offset: z.coerce.number().int().min(0).max(1000).optional(),
});

export function createPublicRoutes(deps: {
  db: Database;
  env: AppEnv;
  serverService: ServerService;
  playerService: PlayerService;
  newsService: NewsService;
  activityService: ActivityService;
}) {
  const router = Router();

  router.get('/health', async (_req, res, next) => {
    try {
      const dbOk = await deps.db.healthCheck();
      res.json({
        status: dbOk ? 'ok' : 'degraded',
        timestamp: new Date().toISOString(),
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/status', async (_req, res, next) => {
    try {
      const status = await deps.serverService.getStatus();
      res.json(status);
    } catch (err) {
      next(err);
    }
  });

  router.get('/leaderboard', validateQuery(leaderboardQuerySchema), async (req, res, next) => {
    try {
      const q = req.query as unknown as z.infer<typeof leaderboardQuerySchema>;
      const data = await deps.playerService.getLeaderboard({
        sortBy: q.sortBy as LeaderboardMetric | undefined,
        search: q.search,
        limit: q.limit,
        offset: q.offset,
      });
      res.json(data);
    } catch (err) {
      next(err);
    }
  });

  router.get('/players/:identifier', async (req, res, next) => {
    try {
      let requesterId: string | undefined;
      let isAdmin = false;
      const authHeader = req.headers.authorization;
      if (authHeader?.startsWith('Bearer ')) {
        try {
          const decoded = jwt.verify(authHeader.slice(7).trim(), deps.env.JWT_SECRET) as { sub: string; tv: number };
          const user = await deps.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [decoded.sub]);
          if (user && user.token_version === decoded.tv) {
            requesterId = user.id;
            isAdmin = user.role === 'admin';
          }
        } catch {
          // Ignore invalid optional token on public route
        }
      }

      const profile = await deps.playerService.getProfile(req.params.identifier, requesterId, isAdmin);
      res.json(profile);
    } catch (err) {
      next(err);
    }
  });

  router.get('/news', validateQuery(newsQuerySchema), async (req, res, next) => {
    try {
      const q = req.query as unknown as z.infer<typeof newsQuerySchema>;
      const posts = await deps.newsService.list({
        category: q.category,
        limit: q.limit,
        offset: q.offset,
      });
      res.json({ posts });
    } catch (err) {
      next(err);
    }
  });

  router.get('/news/:slug', async (req, res, next) => {
    try {
      const post = await deps.newsService.getBySlugOrId(req.params.slug);
      res.json({ post });
    } catch (err) {
      next(err);
    }
  });

  router.get('/activity', async (_req, res, next) => {
    try {
      const items = await deps.activityService.listPublicFeed(20);
      res.json({ items });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
