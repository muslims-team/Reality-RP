import crypto from 'node:crypto';
import cors from 'cors';
import express from 'express';
import helmet from 'helmet';
import type { AppEnv } from './config/env.js';
import type { Database } from './db/client.js';
import { createAuthMiddleware } from './middleware/auth.js';
import { errorHandler, notFoundHandler } from './middleware/errorHandler.js';
import { createRateLimiters } from './middleware/rateLimit.js';
import { createAdminRoutes } from './routes/adminRoutes.js';
import { createAuthRoutes } from './routes/authRoutes.js';
import { createBotRoutes } from './routes/botRoutes.js';
import { createClientRoutes } from './routes/clientRoutes.js';
import { createPluginRoutes, type OutboundPluginMessage } from './routes/pluginRoutes.js';
import { createPublicRoutes } from './routes/publicRoutes.js';
import { createUserRoutes } from './routes/userRoutes.js';
import { ActivityService } from './services/activityService.js';
import { AuthService } from './services/authService.js';
import { CharacterService } from './services/characterService.js';
import { DiscordRoleService } from './services/discordRoleService.js';
import { EconomyService } from './services/economyService.js';
import { LinkService } from './services/linkService.js';
import { NewsService } from './services/newsService.js';
import { PhoneService } from './services/phoneService.js';
import { PlayerService } from './services/playerService.js';
import { ServerService } from './services/serverService.js';
import { RealtimeHub } from './websocket/hub.js';

export function createApp(deps: { db: Database; env: AppEnv }) {
  const { db, env } = deps;
  const app = express();
  app.set('trust proxy', 1);

  const outboundPluginQueue: OutboundPluginMessage[] = [];
  const authOutboundQueue: OutboundPluginMessage[] = [];
  const enqueuePluginEvent = (type: OutboundPluginMessage['type'], payload: unknown) => {
    authOutboundQueue.push({
      id: crypto.randomUUID(),
      type,
      payload,
      createdAt: Date.now(),
    });
    if (authOutboundQueue.length > 60) {
      authOutboundQueue.shift();
    }
  };

  const hub = new RealtimeHub(env);
  const activityService = new ActivityService(db, hub);
  const serverService = new ServerService(db, env, hub, activityService);
  const playerService = new PlayerService(db, hub, activityService);
  const linkService = new LinkService(db, hub, activityService, enqueuePluginEvent);
  const discordRoleService = new DiscordRoleService(db, env, hub, serverService, activityService, enqueuePluginEvent);
  const economyService = new EconomyService(db, activityService);
  const characterService = new CharacterService(db, activityService);
  const phoneService = new PhoneService(db, activityService);
  const newsService = new NewsService(db, hub, activityService);
  const authService = new AuthService(db, env, activityService, linkService);

  const authMiddleware = createAuthMiddleware(db, env);
  const limiters = createRateLimiters(env.NODE_ENV === 'test');

  app.use(
    helmet({
      crossOriginResourcePolicy: { policy: 'cross-origin' },
    })
  );

  app.use(
    cors({
      origin: (origin, callback) => {
        if (!origin) {
          callback(null, true);
          return;
        }
        if (env.corsOrigins.includes(origin) || (!env.isProduction && origin.startsWith('http://localhost:'))) {
          callback(null, true);
          return;
        }
        callback(new Error('Origin not allowed by CORS'));
      },
      credentials: true,
    })
  );

  app.use(express.json({ limit: '256kb' }));

  app.get('/', (_req, res) => {
    res.json({
      service: 'Vespera Minecraft Ecosystem API',
      version: '1.0.0',
      health: '/api/public/health',
    });
  });

  app.use('/api/auth', createAuthRoutes(authService, env, {
    requireUser: authMiddleware.requireUser,
    authLimiter: limiters.auth,
  }));

  app.use('/api/public', limiters.publicApi, createPublicRoutes({
    db,
    env,
    serverService,
    playerService,
    newsService,
    activityService,
  }));

  app.use('/api/client', createClientRoutes({
    linkService,
    discordRoleService,
    characterService,
    requireUser: authMiddleware.requireUser,
    linkingLimiter: limiters.linking,
  }));

  app.use('/api', createUserRoutes({
    db,
    linkService,
    requireUser: authMiddleware.requireUser,
    linkingLimiter: limiters.linking,
  }));

  app.use('/api/admin', createAdminRoutes({
    db,
    hub,
    serverService,
    newsService,
    linkService,
    activityService,
    requireUser: authMiddleware.requireUser,
    requireAdmin: authMiddleware.requireAdmin,
    adminLimiter: limiters.admin,
  }));

  app.use('/api/plugin', createPluginRoutes({
    db,
    hub,
    serverService,
    playerService,
    linkService,
    discordRoleService,
    economyService,
    characterService,
    phoneService,
    newsService,
    activityService,
    requirePluginKey: authMiddleware.requirePluginKey,
    outboundQueue: outboundPluginQueue,
    authOutboundQueue,
  }));

  app.use('/api/bot', createBotRoutes({
    hub,
    serverService,
    playerService,
    linkService,
    discordRoleService,
    activityService,
    requireBotKey: authMiddleware.requireBotKey,
    outboundQueue: outboundPluginQueue,
  }));

  app.use(notFoundHandler);
  app.use(errorHandler);

  return {
    app,
    hub,
    services: {
      activityService,
      serverService,
      playerService,
      linkService,
      discordRoleService,
      economyService,
      characterService,
      phoneService,
      newsService,
      authService,
    },
  };
}
