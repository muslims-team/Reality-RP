import { Router } from 'express';
import { z } from 'zod';
import { validateBody } from '../middleware/validate.js';
import { sanitizeUser } from '../services/authService.js';
import type { CharacterService } from '../services/characterService.js';
import type { DiscordRoleService } from '../services/discordRoleService.js';
import type { LinkService } from '../services/linkService.js';
import type { UserRecord } from '../types/domain.js';

const unlinkStatusSchema = z.object({
  transactionId: z.string().uuid(),
  txSecret: z.string().min(16).max(200),
});

const clientLinkSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().trim().min(1).max(32),
  offlineMode: z.boolean().optional(),
});

interface AvatarCacheEntry {
  bytes: Buffer;
  contentType: string;
  expiresAt: number;
}

const AVATAR_CACHE_TTL_MS = 5 * 60 * 1000;
const MAX_AVATAR_CACHE = 500;

function resolveDiscordAvatarUrl(user: UserRecord): string {
  if (user.discord_avatar) {
    return `https://cdn.discordapp.com/avatars/${user.discord_id}/${user.discord_avatar}.png?size=128`;
  }
  let index = 0;
  try {
    index = Number((BigInt(user.discord_id) >> 22n) % 6n);
  } catch {
    index = 0;
  }
  return `https://cdn.discordapp.com/embed/avatars/${index}.png`;
}

export function createClientRoutes(deps: {
  linkService: LinkService;
  discordRoleService: DiscordRoleService;
  characterService: CharacterService;
  requireUser: import('express').RequestHandler;
  linkingLimiter: import('express').RequestHandler;
}) {
  const router = Router();
  const avatarCache = new Map<string, AvatarCacheEntry>();

  const buildAccountPayload = async (user: UserRecord) => {
    const link = await deps.discordRoleService.fetchLinkedRowByUserId(user.id);
    const linkingStatus = !link
      ? 'UNLINKED'
      : link.link_status !== 'active'
        ? 'BLOCKED'
        : 'LINKED';

    return {
      user: sanitizeUser(user),
      linked: Boolean(link),
      linkingStatus,
      linkedVia: link?.linked_via ?? null,
      verifiedAt: link?.verified_at ?? null,
      verificationStatus: link ? link.last_verification_status : 'not_linked',
      lastVerifiedAt: link?.last_verified_at ?? null,
      inGuild: link?.discord_in_guild === null || link?.discord_in_guild === undefined
        ? null
        : Boolean(link.discord_in_guild),
      minecraft: link
        ? {
            uuid: link.player_uuid,
            username: link.player_username,
          }
        : null,
      avatarPath: '/api/client/avatar',
    };
  };

  router.get('/account', deps.requireUser, async (req, res, next) => {
    try {
      const payload = await buildAccountPayload(req.user!);
      res.json(payload);
    } catch (err) {
      next(err);
    }
  });

  router.post('/account/refresh', deps.requireUser, deps.linkingLimiter, async (req, res, next) => {
    try {
      const refreshResult = await deps.discordRoleService.refreshUserVerification(req.user!.id);
      // Reload user in case Discord username/avatar changed during live refresh
      const freshLink = await deps.discordRoleService.fetchLinkedRowByUserId(req.user!.id);
      const user = req.user!;
      if (freshLink) {
        user.discord_username = freshLink.discord_username;
        user.discord_global_name = freshLink.discord_global_name;
        user.discord_avatar = freshLink.discord_avatar;
      }
      const payload = await buildAccountPayload(user);
      res.json({
        ...payload,
        refresh: {
          liveRefreshed: refreshResult.refreshed,
          botOnline: refreshResult.botOnline,
          checkedAt: refreshResult.lastVerifiedAt,
        },
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/avatar', deps.requireUser, async (req, res) => {
    const user = req.user!;
    const cacheKey = `${user.discord_id}:${user.discord_avatar ?? 'default'}`;
    const cached = avatarCache.get(cacheKey);
    if (cached && cached.expiresAt > Date.now()) {
      res.setHeader('Content-Type', cached.contentType);
      res.setHeader('Cache-Control', 'private, max-age=300');
      res.send(cached.bytes);
      return;
    }

    const targetUrl = resolveDiscordAvatarUrl(user);
    try {
      const upstream = await fetch(targetUrl, { signal: AbortSignal.timeout(5000) });
      if (!upstream.ok) {
        res.status(502).json({ error: { code: 'AVATAR_FETCH_FAILED', message: 'Could not retrieve Discord avatar' } });
        return;
      }
      const arrayBuf = await upstream.arrayBuffer();
      const bytes = Buffer.from(arrayBuf);
      const contentType = upstream.headers.get('content-type') || 'image/png';

      if (avatarCache.size >= MAX_AVATAR_CACHE) {
        const firstKey = avatarCache.keys().next().value;
        if (firstKey) avatarCache.delete(firstKey);
      }
      avatarCache.set(cacheKey, {
        bytes,
        contentType,
        expiresAt: Date.now() + AVATAR_CACHE_TTL_MS,
      });

      res.setHeader('Content-Type', contentType);
      res.setHeader('Cache-Control', 'private, max-age=300');
      res.send(bytes);
    } catch {
      res.status(502).json({ error: { code: 'AVATAR_UNREACHABLE', message: 'Discord avatar service unreachable' } });
    }
  });

  router.post('/link', deps.requireUser, deps.linkingLimiter, validateBody(clientLinkSchema), async (req, res, next) => {
    try {
      await deps.linkService.linkFromClientProfile(req.user!.id, req.body);
      const refreshResult = await deps.discordRoleService.refreshUserVerification(req.user!.id).catch(() => null);
      const payload = await buildAccountPayload(req.user!);
      res.json({
        ...payload,
        refresh: refreshResult
          ? {
              liveRefreshed: refreshResult.refreshed,
              botOnline: refreshResult.botOnline,
              checkedAt: refreshResult.lastVerifiedAt,
            }
          : undefined,
      });
    } catch (err) {
      next(err);
    }
  });

  router.post('/unlink/request', deps.requireUser, deps.linkingLimiter, async (req, res, next) => {
    try {
      const tx = await deps.linkService.requestUnlinkWithDm(req.user!.id);
      res.json(tx);
    } catch (err) {
      next(err);
    }
  });

  router.post('/unlink/status', deps.linkingLimiter, validateBody(unlinkStatusSchema), async (req, res, next) => {
    try {
      const status = await deps.linkService.getUnlinkStatus(req.body.transactionId, req.body.txSecret);
      res.json(status);
    } catch (err) {
      next(err);
    }
  });

  router.get('/character', deps.requireUser, async (req, res, next) => {
    try {
      const link = await deps.discordRoleService.fetchLinkedRowByUserId(req.user!.id);
      if (!link) {
        res.json({ linked: false, selection: null });
        return;
      }
      const selection = await deps.characterService.getSelectionState(link.player_uuid);
      res.json({ linked: true, selection });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
