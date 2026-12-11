import http from 'node:http';
import type { AddressInfo } from 'node:net';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import request from 'supertest';
import WebSocket from 'ws';
import { createApp } from '../src/app.js';
import { loadEnv } from '../src/config/env.js';
import { createDatabase, type Database } from '../src/db/client.js';
import { runMigrations } from '../src/db/migrations.js';
import { seedDatabase } from '../src/db/seed.js';

function waitForEvent(ws: WebSocket, targetType: string, timeoutMs = 4000): Promise<Record<string, unknown>> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      cleanup();
      reject(new Error(`Timed out waiting for WS event: ${targetType}`));
    }, timeoutMs);

    const onMessage = (raw: WebSocket.RawData) => {
      try {
        const parsed = JSON.parse(raw.toString('utf8')) as { type: string; payload: Record<string, unknown> };
        if (parsed.type === targetType) {
          cleanup();
          resolve(parsed.payload);
        }
      } catch {
        // ignore
      }
    };

    const cleanup = () => {
      clearTimeout(timer);
      ws.off('message', onMessage);
    };

    ws.on('message', onMessage);
  });
}

describe('Real-Time WebSocket Hub & Heartbeat Watchdog', () => {
  let db: Database;
  let server: http.Server;
  let hub: ReturnType<typeof createApp>['hub'];
  let services: ReturnType<typeof createApp>['services'];
  let baseUrl = '';
  let wsBase = '';

  const env = loadEnv({
    NODE_ENV: 'test',
    DATABASE_URL: ':memory:',
    JWT_SECRET: 'test-jwt-secret-key-minimum-32-characters',
    PLUGIN_API_KEY: 'ws-plugin-secret-key',
    BOT_API_KEY: 'ws-bot-secret-key',
    HEARTBEAT_TIMEOUT_SECONDS: '30',
  });

  beforeAll(async () => {
    db = await createDatabase(':memory:');
    await runMigrations(db);
    await seedDatabase(db, env);
    const created = createApp({ db, env });
    hub = created.hub;
    services = created.services;
    server = http.createServer(created.app);
    server.on('upgrade', (req, socket, head) => hub.handleUpgrade(req, socket, head));

    await new Promise<void>((resolve) => {
      server.listen(0, '127.0.0.1', () => resolve());
    });
    const addr = server.address() as AddressInfo;
    baseUrl = `http://127.0.0.1:${addr.port}`;
    wsBase = `ws://127.0.0.1:${addr.port}`;
  });

  afterAll(async () => {
    hub.close();
    await new Promise<void>((resolve) => server.close(() => resolve()));
    await db.close();
  });

  it('rejects unauthenticated plugin/bot WebSocket upgrades', async () => {
    await expect(
      new Promise((resolve, reject) => {
        const ws = new WebSocket(`${wsBase}/ws/plugin`, { headers: { 'X-Plugin-Key': 'wrong-key' } });
        ws.on('open', () => resolve('opened'));
        ws.on('error', reject);
      })
    ).rejects.toThrow();
  });

  it('streams join, chat, and status events across plugin, bot, and public WebSockets without loops', async () => {
    const pluginWs = new WebSocket(`${wsBase}/ws/plugin`, { headers: { 'X-Plugin-Key': env.PLUGIN_API_KEY } });
    const botWs = new WebSocket(`${wsBase}/ws/bot`, { headers: { 'X-Bot-Key': env.BOT_API_KEY } });
    const publicWs = new WebSocket(`${wsBase}/ws/public`);

    await Promise.all([
      waitForEvent(pluginWs, 'connected'),
      waitForEvent(botWs, 'connected'),
      waitForEvent(publicWs, 'connected'),
    ]);

    const joinBotPromise = waitForEvent(botWs, 'mc:join');
    const joinPublicPromise = waitForEvent(publicWs, 'player:join');

    await request(baseUrl)
      .post('/api/plugin/players/join')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: '770e8400-e29b-41d4-a716-446655440002',
        username: 'AlexMiner',
        world: 'world',
        playersOnline: 1,
        maxPlayers: 20,
      })
      .expect(200);

    const botJoin = await joinBotPromise;
    const pubJoin = await joinPublicPromise;
    expect(botJoin.username).toBe('AlexMiner');
    expect(pubJoin.username).toBe('AlexMiner');

    // Discord chat -> delivered to plugin WS
    const pluginChatPromise = waitForEvent(pluginWs, 'discord:chat');
    await request(baseUrl)
      .post('/api/bot/chat')
      .set('X-Bot-Key', env.BOT_API_KEY)
      .send({
        discordId: '333333333333333333',
        discordUsername: 'alex_dc',
        displayName: 'AlexDC',
        message: 'Welcome online!',
      })
      .expect(200);

    const receivedChat = await pluginChatPromise;
    expect(receivedChat.message).toBe('Welcome online!');

    // Verify watchdog marks server offline and closes active session when heartbeat goes stale
    const staleTime = new Date(Date.now() - 120_000).toISOString();
    await db.execute('UPDATE server_status SET last_heartbeat_at = ? WHERE id = ?', [staleTime, 'primary']);

    const botStatusOffline = waitForEvent(botWs, 'mc:status');
    await services.serverService.checkHeartbeatTimeout();
    const statusEvt = await botStatusOffline;
    expect(statusEvt.online).toBe(false);

    const finalStatus = await request(baseUrl).get('/api/public/status').expect(200);
    expect(finalStatus.body.online).toBe(false);
    expect(finalStatus.body.playersOnline).toBe(0);

    pluginWs.close();
    botWs.close();
    publicWs.close();
  });
});
