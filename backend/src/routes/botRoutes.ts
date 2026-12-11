import crypto from 'node:crypto';
import { Router } from 'express';
import { z } from 'zod';
import { validateBody } from '../middleware/validate.js';
import type { ActivityService } from '../services/activityService.js';
import type { DiscordRoleService } from '../services/discordRoleService.js';
import type { LinkService } from '../services/linkService.js';
import type { LeaderboardMetric, PlayerService } from '../services/playerService.js';
import type { ServerService } from '../services/serverService.js';
import { isUuidLike, normalizeUuid } from '../utils/crypto.js';
import { ForbiddenError } from '../utils/errors.js';
import type { RealtimeHub } from '../websocket/hub.js';
import type { OutboundPluginMessage } from './pluginRoutes.js';

const discordProfileSchema = z.object({
  discordId: z.string().regex(/^\d{17,22}$/),
  username: z.string().min(1).max(64),
  globalName: z.string().max(64).nullable().optional(),
  avatar: z.string().max(128).nullable().optional(),
});

const botVerifyLinkSchema = discordProfileSchema.extend({
  code: z.string().trim().min(4).max(20),
});

const botUnlinkSchema = z.object({
  discordId: z.string().regex(/^\d{17,22}$/),
});

const botChatSchema = z.object({
  discordId: z.string().regex(/^\d{17,22}$/),
  discordUsername: z.string().min(1).max(64),
  displayName: z.string().min(1).max(64),
  message: z.string().trim().min(1).max(400),
});

const botConfigUpdateSchema = z.object({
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

const roleCheckResultSchema = z.object({
  requestId: z.string().uuid(),
  discordId: z.string().regex(/^\d{17,22}$/),
  guildId: z.string().regex(/^\d{17,22}$/),
  inGuild: z.boolean(),
  roleIds: z.array(z.string()).max(200),
  username: z.string().max(64).optional(),
  globalName: z.string().max(64).nullable().optional(),
  avatar: z.string().max(128).nullable().optional(),
  error: z.string().max(300).optional(),
});

const memberStateSchema = z.object({
  discordId: z.string().regex(/^\d{17,22}$/),
  guildId: z.string().regex(/^\d{17,22}$/),
  inGuild: z.boolean(),
  roleIds: z.array(z.string()).max(200),
  username: z.string().max(64).optional(),
  globalName: z.string().max(64).nullable().optional(),
  avatar: z.string().max(128).nullable().optional(),
});

const dmStatusSchema = z.object({
  transactionId: z.string().uuid(),
  delivered: z.boolean(),
  error: z.string().max(300).optional(),
});

const unlinkConfirmSchema = z.object({
  discordId: z.string().regex(/^\d{17,22}$/),
  code: z.string().trim().min(4).max(32),
  transactionId: z.string().uuid().optional(),
});

const unlinkCancelSchema = z.object({
  discordId: z.string().regex(/^\d{17,22}$/),
  transactionId: z.string().uuid().optional(),
});

const botLogSchema = z.object({
  level: z.enum(['info', 'warn', 'error']).default('info'),
  eventType: z.string().min(1).max(64),
  message: z.string().min(1).max(1000),
  metadata: z.record(z.unknown()).optional(),
});

export function createBotRoutes(deps: {
  hub: RealtimeHub;
  serverService: ServerService;
  playerService: PlayerService;
  linkService: LinkService;
  discordRoleService: DiscordRoleService;
  activityService: ActivityService;
  requireBotKey: import('express').RequestHandler;
  outboundQueue: OutboundPluginMessage[];
}) {
  const router = Router();
  router.use(deps.requireBotKey);

  router.get('/config', async (_req, res, next) => {
    try {
      const config = await deps.serverService.getBotConfig();
      res.json({ config });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/config', validateBody(botConfigUpdateSchema), async (req, res, next) => {
    try {
      const config = await deps.serverService.updateBotConfig(req.body);
      res.json({ config });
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

  router.get('/leaderboard', async (req, res, next) => {
    try {
      const sortBy = (typeof req.query.sortBy === 'string' ? req.query.sortBy : 'playtime') as LeaderboardMetric;
      const limit = req.query.limit ? Number(req.query.limit) : 10;
      const data = await deps.playerService.getLeaderboard({ sortBy, limit });
      res.json(data);
    } catch (err) {
      next(err);
    }
  });

  router.get('/players/:identifier', async (req, res, next) => {
    try {
      const profile = await deps.playerService.getProfile(req.params.identifier, undefined, false);
      res.json(profile);
    } catch (err) {
      next(err);
    }
  });

  router.get('/discord-users/:discordId/player', async (req, res, next) => {
    try {
      const player = await deps.playerService.getByDiscordId(req.params.discordId);
      res.json({ player });
    } catch (err) {
      next(err);
    }
  });

  router.post('/link/initiate', validateBody(discordProfileSchema), async (req, res, next) => {
    try {
      const result = await deps.linkService.initiateFromDiscordBot(req.body);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/link/verify', validateBody(botVerifyLinkSchema), async (req, res, next) => {
    try {
      const { code, ...profile } = req.body;
      const result = await deps.linkService.verifyFromDiscordBot(profile, code);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/unlink', validateBody(botUnlinkSchema), async (req, res, next) => {
    try {
      await deps.linkService.unlinkByDiscordId(req.body.discordId);
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/unlink/dm-status', validateBody(dmStatusSchema), async (req, res, next) => {
    try {
      await deps.linkService.markUnlinkDmDelivery(req.body.transactionId, req.body.delivered, req.body.error);
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/unlink/confirm', validateBody(unlinkConfirmSchema), async (req, res, next) => {
    try {
      const result = await deps.linkService.confirmUnlinkWithCode(req.body);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/unlink/cancel', validateBody(unlinkCancelSchema), async (req, res, next) => {
    try {
      const result = await deps.linkService.cancelUnlinkFromBot(req.body.discordId, req.body.transactionId);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/role-check-result', validateBody(roleCheckResultSchema), async (req, res, next) => {
    try {
      const matched = deps.discordRoleService.resolveBotMemberCheck(req.body);
      res.json({ ok: true, matched });
    } catch (err) {
      next(err);
    }
  });

  router.post('/member-state', validateBody(memberStateSchema), async (req, res, next) => {
    try {
      const result = await deps.discordRoleService.handleBotMemberStateEvent(req.body);
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.get('/auth-lookup/:identifier', async (req, res, next) => {
    try {
      const raw = req.params.identifier.trim();
      let link = null;
      if (/^\d{17,22}$/.test(raw)) {
        link = await deps.discordRoleService.fetchLinkedRowByDiscordId(raw);
      } else if (isUuidLike(raw)) {
        link = await deps.discordRoleService.fetchLinkedRowByUuid(normalizeUuid(raw));
      } else {
        const profile = await deps.playerService.getProfile(raw, undefined, true).catch(() => null);
        if (profile) {
          link = await deps.discordRoleService.fetchLinkedRowByUuid(profile.uuid);
        }
      }
      if (!link) {
        res.json({ found: false, link: null });
        return;
      }
      res.json({
        found: true,
        link: {
          linkId: link.link_id,
          linkedVia: link.linked_via,
          verifiedAt: link.verified_at,
          linkStatus: link.link_status,
          lastVerificationStatus: link.last_verification_status,
          lastVerifiedAt: link.last_verified_at,
          discordInGuild: link.discord_in_guild === null ? null : Boolean(link.discord_in_guild),
          discordId: link.discord_id,
          discordUsername: link.discord_username,
          playerUuid: link.player_uuid,
          playerUsername: link.player_username,
        },
      });
    } catch (err) {
      next(err);
    }
  });

  router.post('/chat', validateBody(botChatSchema), async (req, res, next) => {
    try {
      const cfg = await deps.serverService.getBotConfig();
      if (!cfg.relayChat) {
        res.json({ ok: true, relayed: false, reason: 'relay_disabled' });
        return;
      }

      const linkedPlayer = await deps.playerService.getByDiscordId(req.body.discordId);
      if (cfg.requireLinkForDiscordChat && !linkedPlayer) {
        throw new ForbiddenError('Account link required to chat from Discord', 'LINK_REQUIRED');
      }

      const payload = {
        source: 'discord',
        discordId: req.body.discordId,
        discordUsername: req.body.discordUsername,
        displayName: req.body.displayName,
        linkedMinecraftName: linkedPlayer?.username ?? null,
        message: req.body.message,
      };

      // Deliver only to Minecraft plugin (never back to Discord bot to prevent loops)
      const wsDelivered = deps.hub.sendToPlugin('discord:chat', payload);
      if (wsDelivered === 0) {
        deps.outboundQueue.push({
          id: crypto.randomUUID(),
          type: 'discord:chat',
          payload,
          createdAt: Date.now(),
        });
        if (deps.outboundQueue.length > 30) {
          deps.outboundQueue.shift();
        }
      }

      res.json({ ok: true, relayed: true, wsDelivered });
    } catch (err) {
      next(err);
    }
  });

  router.post('/log', validateBody(botLogSchema), async (req, res, next) => {
    try {
      await deps.activityService.log({
        source: 'discord',
        level: req.body.level,
        eventType: req.body.eventType,
        message: req.body.message,
        metadata: req.body.metadata,
      });
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
