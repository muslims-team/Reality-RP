import { Router } from 'express';
import { z } from 'zod';
import type { Database } from '../db/client.js';
import { validateBody } from '../middleware/validate.js';
import type { ActivityService } from '../services/activityService.js';
import type { CharacterService } from '../services/characterService.js';
import type { DiscordRoleService } from '../services/discordRoleService.js';
import type { EconomyService } from '../services/economyService.js';
import type { LinkService } from '../services/linkService.js';
import type { NewsService } from '../services/newsService.js';
import type { PhoneService } from '../services/phoneService.js';
import type { PlayerService } from '../services/playerService.js';
import type { ServerService } from '../services/serverService.js';
import { normalizeUuid } from '../utils/crypto.js';
import type { RealtimeHub } from '../websocket/hub.js';

const heartbeatSchema = z.object({
  online: z.boolean().default(true),
  playersOnline: z.number().int().min(0).max(5000),
  maxPlayers: z.number().int().min(1).max(5000),
  version: z.string().min(1).max(64),
  software: z.string().min(1).max(64).default('Paper'),
  motd: z.string().max(512).nullable().optional(),
  tps: z.number().min(0).max(25).nullable().optional(),
  uptimeSeconds: z.number().int().min(0).default(0),
  onlinePlayers: z
    .array(
      z.object({
        uuid: z.string().min(32).max(36),
        username: z.string().min(1).max(32),
        world: z.string().max(64).optional(),
      })
    )
    .optional(),
});

const lifecycleSchema = z.object({
  event: z.enum(['started', 'stopped']),
  version: z.string().max(64).optional(),
  maxPlayers: z.number().int().min(1).max(5000).optional(),
});

const joinSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  world: z.string().max(64).nullable().optional(),
  playersOnline: z.number().int().min(0).optional(),
  maxPlayers: z.number().int().min(1).optional(),
});

const statsDeltaSchema = z
  .object({
    kills: z.number().int().min(0).optional(),
    deaths: z.number().int().min(0).optional(),
    blocksBroken: z.number().int().min(0).optional(),
    blocksPlaced: z.number().int().min(0).optional(),
    mobKills: z.number().int().min(0).optional(),
    playtimeSeconds: z.number().int().min(0).optional(),
  })
  .optional();

const leaveSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  sessionDurationSeconds: z.number().int().min(0).optional(),
  statsDelta: statsDeltaSchema,
  world: z.string().max(64).nullable().optional(),
  playersOnline: z.number().int().min(0).optional(),
});

const statsBatchSchema = z.object({
  players: z
    .array(
      z.object({
        uuid: z.string().min(32).max(36),
        username: z.string().min(1).max(32),
        world: z.string().max(64).nullable().optional(),
        statsDelta: statsDeltaSchema.default({}),
      })
    )
    .max(250),
});

const chatSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  message: z.string().trim().min(1).max(500),
  world: z.string().max(64).optional(),
});

const initiateLinkSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
});

const verifyLinkSchema = z.object({
  code: z.string().trim().min(4).max(20),
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
});

const pluginLogSchema = z.object({
  level: z.enum(['info', 'warn', 'error']).default('info'),
  eventType: z.string().min(1).max(64),
  message: z.string().min(1).max(1000),
  metadata: z.record(z.unknown()).optional(),
});

const verifyJoinSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  guildId: z.string().regex(/^\d{17,22}$/).optional(),
  requiredRoleIds: z.array(z.string().regex(/^\d{17,22}$/)).max(50).optional(),
  roleMatchMode: z.enum(['any', 'all']).optional(),
});

const verifyBatchSchema = z.object({
  players: z.array(z.object({ uuid: z.string().min(32).max(36) })).max(250),
  guildId: z.string().regex(/^\d{17,22}$/).optional(),
  requiredRoleIds: z.array(z.string().regex(/^\d{17,22}$/)).max(50).optional(),
  roleMatchMode: z.enum(['any', 'all']).optional(),
});

const economyAccountSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  characterId: z.string().uuid().optional(),
  startingWalletCents: z.number().int().min(0).max(1_000_000_000_000).optional(),
  startingBankCents: z.number().int().min(0).max(1_000_000_000_000).optional(),
});

const economyTransferSelfSchema = z.object({
  uuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  characterId: z.string().uuid().optional(),
  amountCents: z.number().int().positive().max(1_000_000_000_000),
  transactionId: z.string().uuid().optional(),
});

const economyPaySchema = z.object({
  fromUuid: z.string().min(32).max(36),
  fromUsername: z.string().min(1).max(32),
  fromCharacterId: z.string().uuid().optional(),
  targetIdentifier: z.string().trim().min(1).max(36),
  amountCents: z.number().int().positive().max(1_000_000_000_000),
  transactionId: z.string().uuid().optional(),
});

const clothingItemSchema = z.object({
  id: z.string().min(1).max(48),
  color: z.string().min(1).max(32),
});

const appearanceSchema = z.object({
  modelType: z.enum(['classic', 'slim']).default('classic'),
  skinTone: z.string().min(1).max(32).default('medium'),
  hairStyle: z.string().min(1).max(32).default('short_fade'),
  hairColor: z.string().min(1).max(32).default('dark_brown'),
  eyeColor: z.string().min(1).max(32).default('brown'),
});

const clothingConfigSchema = z.object({
  tshirt: clothingItemSchema.optional(),
  hoodie: clothingItemSchema.optional(),
  jacket: clothingItemSchema.optional(),
  pants: clothingItemSchema.optional(),
  shorts: clothingItemSchema.optional(),
  shoes: clothingItemSchema.optional(),
  accessories: clothingItemSchema.optional(),
});

const characterCreateSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  slotIndex: z.number().int().min(0).max(2),
  firstName: z.string().min(1).max(40),
  lastName: z.string().min(1).max(40),
  age: z.number().int(),
  gender: z.string().min(1).max(16),
  nationality: z.string().min(1).max(64),
  birthMonth: z.number().int(),
  birthDay: z.number().int(),
  appearance: appearanceSchema.optional(),
  clothing: clothingConfigSchema.optional(),
  startingWalletCents: z.number().int().min(0).max(1_000_000_000_000).optional(),
  startingBankCents: z.number().int().min(0).max(1_000_000_000_000).optional(),
});

const characterSelectSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  username: z.string().min(1).max(32),
  characterId: z.string().uuid(),
  slotIndex: z.number().int().min(0).max(2).optional(),
});

const characterAppearanceUpdateSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  appearance: appearanceSchema.partial().optional(),
  clothing: clothingConfigSchema.optional(),
});

const characterRpStateSaveSchema = z.object({
  characterId: z.string().uuid(),
  inventory: z.record(z.unknown()).optional(),
  jobs: z.record(z.unknown()).optional(),
  vehicles: z.array(z.unknown()).optional(),
  properties: z.array(z.unknown()).optional(),
  phone: z.record(z.unknown()).optional(),
  licenses: z.array(z.unknown()).optional(),
  skills: z.record(z.unknown()).optional(),
  progression: z.record(z.unknown()).optional(),
  history: z.array(z.unknown()).optional(),
});

const contactUpsertSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  contactName: z.string().trim().min(1).max(32),
  phoneNumber: z.string().trim().min(3).max(24),
});

const contactDeleteSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  contactId: z.string().uuid(),
});

const dmStartSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  targetPhoneNumber: z.string().trim().min(3).max(24).optional(),
  targetCharacterId: z.string().uuid().optional(),
  channelApp: z.enum(['messages', 'discord_rp']).optional(),
});

const groupCreateSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  title: z.string().trim().min(2).max(40),
  channelApp: z.enum(['messages', 'discord_rp']).optional(),
  memberPhoneNumbers: z.array(z.string().trim().min(3).max(24)).max(25).optional(),
  memberCharacterIds: z.array(z.string().uuid()).max(25).optional(),
});

const groupMemberSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  conversationId: z.string().uuid(),
  targetPhoneNumber: z.string().trim().min(3).max(24).optional(),
  targetCharacterId: z.string().uuid().optional(),
});

const messageSendSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  conversationId: z.string().uuid(),
  body: z.string().trim().min(1).max(500),
});

const callStartSchema = z.object({
  playerUuid: z.string().min(32).max(36),
  characterId: z.string().uuid(),
  targetPhoneNumber: z.string().trim().min(3).max(24),
});

const callUpdateSchema = z.object({
  callId: z.string().uuid(),
  actorUuid: z.string().min(32).max(36),
  status: z.enum(['active', 'declined', 'missed', 'ended']),
  durationSeconds: z.number().int().min(0).max(86400).optional(),
});

const settingsSaveSchema = z.object({
  username: z.string().min(1).max(32).optional(),
  settings: z.record(z.unknown()),
});

export interface OutboundPluginMessage {
  id: string;
  type: 'discord:chat' | 'link:completed' | 'link:revoked' | 'auth:member_updated';
  payload: unknown;
  createdAt: number;
}

export function createPluginRoutes(deps: {
  db: Database;
  hub: RealtimeHub;
  serverService: ServerService;
  playerService: PlayerService;
  linkService: LinkService;
  discordRoleService: DiscordRoleService;
  economyService: EconomyService;
  characterService: CharacterService;
  phoneService: PhoneService;
  newsService: NewsService;
  activityService: ActivityService;
  requirePluginKey: import('express').RequestHandler;
  outboundQueue: OutboundPluginMessage[];
  authOutboundQueue?: OutboundPluginMessage[];
}) {
  const router = Router();
  router.use(deps.requirePluginKey);

  router.post('/heartbeat', validateBody(heartbeatSchema), async (req, res, next) => {
    try {
      const normalizedPlayers = req.body.onlinePlayers?.map((p: { uuid: string; username: string; world?: string }) => ({
        ...p,
        uuid: normalizeUuid(p.uuid),
      }));
      const status = await deps.serverService.recordHeartbeat({
        ...req.body,
        onlinePlayers: normalizedPlayers,
      });
      res.json({ ok: true, online: status.online, playersOnline: status.playersOnline });
    } catch (err) {
      next(err);
    }
  });

  router.post('/lifecycle', validateBody(lifecycleSchema), async (req, res, next) => {
    try {
      if (req.body.event === 'started') {
        const status = await deps.serverService.recordHeartbeat({
          online: true,
          playersOnline: 0,
          maxPlayers: req.body.maxPlayers ?? 20,
          version: req.body.version ?? '26.1.2',
          software: 'Paper',
          uptimeSeconds: 0,
          onlinePlayers: [],
        });
        res.json({ ok: true, status });
      } else {
        await deps.serverService.markServerOffline('server_stop');
        res.json({ ok: true });
      }
    } catch (err) {
      next(err);
    }
  });

  router.post('/players/join', validateBody(joinSchema), async (req, res, next) => {
    try {
      const result = await deps.playerService.handleJoin(req.body);
      res.json({ ok: true, player: result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/players/leave', validateBody(leaveSchema), async (req, res, next) => {
    try {
      const result = await deps.playerService.handleLeave(req.body);
      res.json({ ok: true, player: result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/players/stats', validateBody(statsBatchSchema), async (req, res, next) => {
    try {
      const result = await deps.playerService.syncStatsBatch(req.body.players);
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/chat', validateBody(chatSchema), async (req, res, next) => {
    try {
      const uuid = normalizeUuid(req.body.uuid);
      const link = await deps.db.queryOne<{ discord_username: string }>(
        `SELECT u.discord_username FROM linked_accounts la JOIN users u ON u.id = la.user_id WHERE la.player_uuid = ?`,
        [uuid]
      );
      // Relay only to Discord (never back to Minecraft plugin to prevent loops)
      const deliveredToBot = deps.hub.sendToBot('mc:chat', {
        source: 'minecraft',
        uuid,
        username: req.body.username,
        discordUsername: link?.discord_username ?? null,
        message: req.body.message,
        world: req.body.world ?? null,
      });
      res.json({ ok: true, deliveredToBot });
    } catch (err) {
      next(err);
    }
  });

  router.post('/link/initiate', validateBody(initiateLinkSchema), async (req, res, next) => {
    try {
      const result = await deps.linkService.initiateFromPlugin(req.body.uuid, req.body.username);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/link/verify', validateBody(verifyLinkSchema), async (req, res, next) => {
    try {
      const result = await deps.linkService.verifyFromPlugin(req.body.code, req.body.uuid, req.body.username);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.get('/players/:uuid/link-status', async (req, res, next) => {
    try {
      const uuid = normalizeUuid(req.params.uuid);
      const row = await deps.db.queryOne<{ discord_id: string; discord_username: string; verified_at: string }>(
        `SELECT u.discord_id, u.discord_username, la.verified_at
         FROM linked_accounts la
         JOIN users u ON u.id = la.user_id
         WHERE la.player_uuid = ?`,
        [uuid]
      );
      res.json({
        linked: Boolean(row),
        discordId: row?.discord_id ?? null,
        discordUsername: row?.discord_username ?? null,
        verifiedAt: row?.verified_at ?? null,
      });
    } catch (err) {
      next(err);
    }
  });

  router.post('/auth/verify-join', validateBody(verifyJoinSchema), async (req, res, next) => {
    try {
      const result = await deps.discordRoleService.verifyPlayerJoinAccess({
        playerUuid: req.body.uuid,
        guildId: req.body.guildId,
        requiredRoleIds: req.body.requiredRoleIds,
        roleMatchMode: req.body.roleMatchMode,
      });
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/auth/verify-batch', validateBody(verifyBatchSchema), async (req, res, next) => {
    try {
      const results: Record<string, unknown> = {};
      for (const item of req.body.players as Array<{ uuid: string }>) {
        const normalized = normalizeUuid(item.uuid);
        results[normalized] = await deps.discordRoleService.verifyPlayerJoinAccess({
          playerUuid: normalized,
          guildId: req.body.guildId,
          requiredRoleIds: req.body.requiredRoleIds,
          roleMatchMode: req.body.roleMatchMode,
        });
      }
      res.json({ results });
    } catch (err) {
      next(err);
    }
  });

  // Fallback poll endpoint in case WebSocket is temporarily unavailable on restricted host
  router.get('/poll', (_req, res) => {
    const cutoff = Date.now() - 30_000;
    while (deps.outboundQueue.length > 0 && deps.outboundQueue[0].createdAt < cutoff) {
      deps.outboundQueue.shift();
    }
    const messages = deps.outboundQueue.splice(0, deps.outboundQueue.length);

    const authQueue = deps.authOutboundQueue ?? [];
    while (authQueue.length > 0 && authQueue[0].createdAt < cutoff) {
      authQueue.shift();
    }
    const authEvents = authQueue.splice(0, authQueue.length);

    res.json({ messages, authEvents });
  });

  router.post('/log', validateBody(pluginLogSchema), async (req, res, next) => {
    try {
      await deps.activityService.log({
        source: 'plugin',
        level: req.body.level,
        eventType: req.body.eventType,
        message: req.body.message,
        metadata: req.body.metadata,
        broadcastBot: req.body.level !== 'info',
      });
      res.json({ ok: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/economy/account', validateBody(economyAccountSchema), async (req, res, next) => {
    try {
      const account = await deps.economyService.syncOrInitAccount(req.body);
      res.json(account);
    } catch (err) {
      next(err);
    }
  });

  router.post('/economy/deposit', validateBody(economyTransferSelfSchema), async (req, res, next) => {
    try {
      const result = await deps.economyService.deposit(req.body);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/economy/withdraw', validateBody(economyTransferSelfSchema), async (req, res, next) => {
    try {
      const result = await deps.economyService.withdraw(req.body);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/economy/pay', validateBody(economyPaySchema), async (req, res, next) => {
    try {
      const result = await deps.economyService.pay(req.body);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.get('/characters/:uuid', async (req, res, next) => {
    try {
      const state = await deps.characterService.getSelectionState(req.params.uuid);
      res.json(state);
    } catch (err) {
      next(err);
    }
  });

  router.post('/characters/create', validateBody(characterCreateSchema), async (req, res, next) => {
    try {
      const character = await deps.characterService.createCharacter(req.body);
      res.status(201).json({ ok: true, character });
    } catch (err) {
      next(err);
    }
  });

  router.post('/characters/select', validateBody(characterSelectSchema), async (req, res, next) => {
    try {
      const result = await deps.characterService.selectCharacter(req.body);
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/characters/appearance', validateBody(characterAppearanceUpdateSchema), async (req, res, next) => {
    try {
      const character = await deps.characterService.updateAppearance(req.body);
      res.json({ ok: true, character });
    } catch (err) {
      next(err);
    }
  });

  router.get('/characters/:uuid/active', async (req, res, next) => {
    try {
      const result = await deps.characterService.getActiveCharacter(req.params.uuid);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/characters/:uuid/rp-state', validateBody(characterRpStateSaveSchema), async (req, res, next) => {
    try {
      const rpState = await deps.characterService.saveRpState({
        playerUuid: req.params.uuid,
        ...req.body,
      });
      res.json({ ok: true, rpState });
    } catch (err) {
      next(err);
    }
  });

  // --- Smartphone, Contacts, Messaging, Groups & Calls ---
  router.get('/phone/:uuid/:characterId/snapshot', async (req, res, next) => {
    try {
      const snapshot = await deps.phoneService.getSnapshot(req.params.uuid, req.params.characterId);
      res.json(snapshot);
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/contacts', validateBody(contactUpsertSchema), async (req, res, next) => {
    try {
      const contact = await deps.phoneService.upsertContact(req.body.playerUuid, req.body.characterId, {
        contactName: req.body.contactName,
        phoneNumber: req.body.phoneNumber,
      });
      res.json({ ok: true, contact });
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/contacts/delete', validateBody(contactDeleteSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.deleteContact(req.body.playerUuid, req.body.characterId, req.body.contactId);
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/conversations/dm', validateBody(dmStartSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.startOrGetDm(req.body.playerUuid, req.body.characterId, req.body);
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/conversations/group', validateBody(groupCreateSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.createGroup(req.body.playerUuid, req.body.characterId, req.body);
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/conversations/group/add-member', validateBody(groupMemberSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.addGroupMember(
        req.body.playerUuid,
        req.body.characterId,
        req.body.conversationId,
        { phoneNumber: req.body.targetPhoneNumber, characterId: req.body.targetCharacterId }
      );
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/conversations/group/remove-member', validateBody(groupMemberSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.removeGroupMember(
        req.body.playerUuid,
        req.body.characterId,
        req.body.conversationId,
        req.body.targetCharacterId ?? req.body.characterId
      );
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/conversations/group/leave', validateBody(groupMemberSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.leaveGroup(
        req.body.playerUuid,
        req.body.characterId,
        req.body.conversationId
      );
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.get('/phone/:uuid/:characterId/conversations/:conversationId/messages', async (req, res, next) => {
    try {
      const result = await deps.phoneService.getMessages(
        req.params.uuid,
        req.params.characterId,
        req.params.conversationId
      );
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/messages/send', validateBody(messageSendSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.sendMessage(
        req.body.playerUuid,
        req.body.characterId,
        req.body.conversationId,
        req.body.body
      );
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/calls/start', validateBody(callStartSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.startCall(
        req.body.playerUuid,
        req.body.characterId,
        req.body.targetPhoneNumber
      );
      res.json({ ok: true, ...result });
    } catch (err) {
      next(err);
    }
  });

  router.post('/phone/calls/status', validateBody(callUpdateSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.updateCallStatus(
        req.body.callId,
        req.body.actorUuid,
        req.body.status,
        req.body.durationSeconds
      );
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  // --- Player Settings & Server Updates ---
  router.get('/settings/:uuid', async (req, res, next) => {
    try {
      const data = await deps.phoneService.getPlayerSettings(req.params.uuid);
      res.json(data);
    } catch (err) {
      next(err);
    }
  });

  router.post('/settings/:uuid', validateBody(settingsSaveSchema), async (req, res, next) => {
    try {
      const result = await deps.phoneService.savePlayerSettings(
        req.params.uuid,
        req.body.username ?? '',
        req.body.settings
      );
      res.json(result);
    } catch (err) {
      next(err);
    }
  });

  router.get('/updates', async (_req, res, next) => {
    try {
      const posts = await deps.newsService.list({ limit: 20 });
      res.json({ updates: posts });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
