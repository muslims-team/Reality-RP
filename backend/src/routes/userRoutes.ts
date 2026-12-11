import { Router } from 'express';
import { z } from 'zod';
import type { Database } from '../db/client.js';
import { validateBody } from '../middleware/validate.js';
import { sanitizeUser } from '../services/authService.js';
import type { LinkService } from '../services/linkService.js';
import { formatPublicPlayer } from '../services/playerService.js';
import type { PlayerRecord, UserRecord } from '../types/domain.js';

const settingsSchema = z.object({
  showProfilePublic: z.boolean().optional(),
  showDiscordOnProfile: z.boolean().optional(),
});

const verifyCodeSchema = z.object({
  code: z.string().trim().min(4).max(20),
});

export function createUserRoutes(deps: {
  db: Database;
  linkService: LinkService;
  requireUser: import('express').RequestHandler;
  linkingLimiter: import('express').RequestHandler;
}) {
  const router = Router();

  router.get('/me', deps.requireUser, async (req, res, next) => {
    try {
      const user = req.user!;
      const link = await deps.db.queryOne<{
        id: string;
        linked_via: string;
        verified_at: string;
        player_uuid: string;
      }>('SELECT id, linked_via, verified_at, player_uuid FROM linked_accounts WHERE user_id = ?', [user.id]);

      let player = null;
      let rank: number | null = null;
      if (link) {
        const playerRow = await deps.db.queryOne<PlayerRecord>('SELECT * FROM players WHERE uuid = ?', [
          link.player_uuid,
        ]);
        if (playerRow) {
          player = formatPublicPlayer(playerRow);
          const ahead = await deps.db.queryOne<{ cnt: number }>(
            'SELECT COUNT(*) AS cnt FROM players WHERE total_playtime_seconds > ?',
            [playerRow.total_playtime_seconds]
          );
          rank = Number(ahead?.cnt ?? 0) + 1;
        }
      }

      res.json({
        user: sanitizeUser(user),
        linkedMinecraft: link
          ? {
              linkId: link.id,
              linkedVia: link.linked_via,
              verifiedAt: link.verified_at,
              player,
              leaderboardPosition: rank,
            }
          : null,
      });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/me/settings', deps.requireUser, validateBody(settingsSchema), async (req, res, next) => {
    try {
      const user = req.user!;
      const body = req.body as z.infer<typeof settingsSchema>;
      const nextPublic =
        body.showProfilePublic !== undefined ? (body.showProfilePublic ? 1 : 0) : user.show_profile_public;
      const nextShowDiscord =
        body.showDiscordOnProfile !== undefined
          ? body.showDiscordOnProfile
            ? 1
            : 0
          : user.show_discord_on_profile;

      await deps.db.execute(
        'UPDATE users SET show_profile_public = ?, show_discord_on_profile = ?, updated_at = ? WHERE id = ?',
        [nextPublic, nextShowDiscord, new Date().toISOString(), user.id]
      );

      const updated = (await deps.db.queryOne<UserRecord>('SELECT * FROM users WHERE id = ?', [user.id]))!;
      res.json({ user: sanitizeUser(updated) });
    } catch (err) {
      next(err);
    }
  });

  router.post('/links/initiate', deps.requireUser, deps.linkingLimiter, async (req, res, next) => {
    try {
      const result = await deps.linkService.initiateFromUser(req.user!.id);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/links/verify', deps.requireUser, deps.linkingLimiter, validateBody(verifyCodeSchema), async (req, res, next) => {
    try {
      const result = await deps.linkService.verifyFromUser(req.user!.id, req.body.code, 'web');
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.delete('/links/me', deps.requireUser, async (req, res, next) => {
    try {
      await deps.linkService.unlinkByUser(req.user!.id);
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
