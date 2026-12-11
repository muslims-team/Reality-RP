import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import request from 'supertest';
import { createApp } from '../src/app.js';
import { loadEnv } from '../src/config/env.js';
import { createDatabase, type Database } from '../src/db/client.js';
import { runMigrations } from '../src/db/migrations.js';
import { seedDatabase } from '../src/db/seed.js';

describe('Vespera Ecosystem Backend API', () => {
  let db: Database;
  let app: ReturnType<typeof createApp>['app'];
  let hub: ReturnType<typeof createApp>['hub'];
  let services: ReturnType<typeof createApp>['services'];

  const env = loadEnv({
    NODE_ENV: 'test',
    DATABASE_URL: ':memory:',
    JWT_SECRET: 'test-jwt-secret-key-minimum-32-characters',
    PLUGIN_API_KEY: 'test-plugin-secret-key',
    BOT_API_KEY: 'test-bot-secret-key',
    ADMIN_DISCORD_IDS: '111111111111111111',
    HEARTBEAT_TIMEOUT_SECONDS: '30',
  });

  let normalToken = '';
  let adminToken = '';

  const testUuid = '550e8400-e29b-41d4-a716-446655440000';
  const testUuid2 = '660e8400-e29b-41d4-a716-446655440001';

  beforeAll(async () => {
    db = await createDatabase(':memory:');
    await runMigrations(db);
    await seedDatabase(db, env);
    const created = createApp({ db, env });
    app = created.app;
    hub = created.hub;
    services = created.services;

    const normalUser = await services.authService.upsertUserFromDiscord({
      id: '222222222222222222',
      username: 'builder_alex',
      global_name: 'Alex',
      avatar: null,
    });
    normalToken = services.authService.issueSession(normalUser).token;

    const adminUser = await services.authService.upsertUserFromDiscord({
      id: '111111111111111111',
      username: 'owner_wizzy',
      global_name: 'Wizzy',
      avatar: null,
    });
    adminToken = services.authService.issueSession(adminUser).token;
  });

  afterAll(async () => {
    hub.close();
    await db.close();
  });

  it('returns healthy status and initial offline server status', async () => {
    const health = await request(app).get('/api/public/health').expect(200);
    expect(health.body.status).toBe('ok');

    const status = await request(app).get('/api/public/status').expect(200);
    expect(status.body.online).toBe(false);
    expect(status.body.version).toBe('26.1.2');
    expect(status.body.software).toBe('Paper');
  });

  it('rejects unauthorized access to protected routes and enforces admin role', async () => {
    await request(app).get('/api/me').expect(401);
    await request(app).post('/api/plugin/heartbeat').send({}).expect(401);
    await request(app).get('/api/bot/status').expect(401);

    await request(app)
      .get('/api/admin/overview')
      .set('Authorization', `Bearer ${normalToken}`)
      .expect(403);

    const adminRes = await request(app)
      .get('/api/admin/overview')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    expect(adminRes.body.integrations.database.healthy).toBe(true);
  });

  it('processes server heartbeat, player join/leave, stats sync, leaderboard, and profile lookup', async () => {
    await request(app)
      .post('/api/plugin/heartbeat')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        online: true,
        playersOnline: 1,
        maxPlayers: 40,
        version: '26.1.2',
        software: 'Paper',
        tps: 19.95,
        uptimeSeconds: 120,
        onlinePlayers: [{ uuid: testUuid, username: 'NotchTest', world: 'world' }],
      })
      .expect(200);

    await request(app)
      .post('/api/plugin/players/join')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: testUuid2,
        username: 'SteveBuilder',
        world: 'world',
        playersOnline: 2,
        maxPlayers: 40,
      })
      .expect(200);

    const statusRes = await request(app).get('/api/public/status').expect(200);
    expect(statusRes.body.online).toBe(true);
    expect(statusRes.body.playersOnline).toBe(2);
    expect(statusRes.body.onlinePlayersList).toHaveLength(2);

    await request(app)
      .post('/api/plugin/players/leave')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: testUuid2,
        username: 'SteveBuilder',
        sessionDurationSeconds: 3600,
        statsDelta: { kills: 4, deaths: 1, blocksBroken: 150, blocksPlaced: 90, mobKills: 22 },
        playersOnline: 1,
      })
      .expect(200);

    const lbRes = await request(app).get('/api/public/leaderboard?sortBy=playtime&search=Steve').expect(200);
    expect(lbRes.body.players).toHaveLength(1);
    expect(lbRes.body.players[0].username).toBe('SteveBuilder');
    expect(lbRes.body.players[0].totalPlaytimeSeconds).toBe(3600);

    const profileRes = await request(app).get('/api/public/players/SteveBuilder').expect(200);
    expect(profileRes.body.uuid).toBe(testUuid2);
    expect(profileRes.body.kills).toBe(4);
    expect(profileRes.body.blocksBroken).toBe(150);
    expect(profileRes.body.leaderboardPosition).toBe(1);
  });

  it('completes bidirectional account linking and unlinking', async () => {
    // Direction 1: Web/Discord -> Minecraft
    const initRes = await request(app)
      .post('/api/links/initiate')
      .set('Authorization', `Bearer ${normalToken}`)
      .expect(200);
    expect(initRes.body.code).toMatch(/^VSP-[A-Z0-9]{6}$/);

    const verifyPlugin = await request(app)
      .post('/api/plugin/link/verify')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        code: initRes.body.code,
        uuid: testUuid2,
        username: 'SteveBuilder',
      })
      .expect(200);
    expect(verifyPlugin.body.linked).toBe(true);
    expect(verifyPlugin.body.discordUsername).toBe('builder_alex');

    const meRes = await request(app)
      .get('/api/me')
      .set('Authorization', `Bearer ${normalToken}`)
      .expect(200);
    expect(meRes.body.linkedMinecraft.player.username).toBe('SteveBuilder');

    const botLookup = await request(app)
      .get('/api/bot/discord-users/222222222222222222/player')
      .set('X-Bot-Key', env.BOT_API_KEY)
      .expect(200);
    expect(botLookup.body.player.username).toBe('SteveBuilder');

    await request(app)
      .delete('/api/links/me')
      .set('Authorization', `Bearer ${normalToken}`)
      .expect(200);

    // Direction 2: Minecraft -> Discord Bot
    const mcInit = await request(app)
      .post('/api/plugin/link/initiate')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: testUuid, username: 'NotchTest' })
      .expect(200);
    expect(mcInit.body.code).toMatch(/^MC-[A-Z0-9]{6}$/);

    const botVerify = await request(app)
      .post('/api/bot/link/verify')
      .set('X-Bot-Key', env.BOT_API_KEY)
      .send({
        discordId: '222222222222222222',
        username: 'builder_alex',
        code: mcInit.body.code,
      })
      .expect(200);
    expect(botVerify.body.linked).toBe(true);
    expect(botVerify.body.playerUsername).toBe('NotchTest');

    const linksList = await request(app)
      .get('/api/admin/links')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    expect(linksList.body.links).toHaveLength(1);

    await request(app)
      .delete(`/api/admin/links/${linksList.body.links[0].id}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
  });

  it('handles chat bridge relay without loops and enforces link requirement when configured', async () => {
    await request(app)
      .post('/api/bot/chat')
      .set('X-Bot-Key', env.BOT_API_KEY)
      .send({
        discordId: '111111111111111111',
        discordUsername: 'owner_wizzy',
        displayName: 'Wizzy',
        message: 'Hello Minecraft from Discord!',
      })
      .expect(200);

    const pollRes = await request(app)
      .get('/api/plugin/poll')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(pollRes.body.messages).toHaveLength(1);
    expect(pollRes.body.messages[0].payload.message).toBe('Hello Minecraft from Discord!');

    // Subsequent poll is empty (already drained) and MC->Discord chat does not loop back to plugin queue
    await request(app)
      .post('/api/plugin/chat')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: testUuid, username: 'NotchTest', message: 'Hi Discord!' })
      .expect(200);

    const pollRes2 = await request(app)
      .get('/api/plugin/poll')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(pollRes2.body.messages).toHaveLength(0);

    // Require link for Discord chat enforcement
    await request(app)
      .patch('/api/admin/bot-config')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ requireLinkForDiscordChat: true })
      .expect(200);

    await request(app)
      .post('/api/bot/chat')
      .set('X-Bot-Key', env.BOT_API_KEY)
      .send({
        discordId: '999999999999999999',
        discordUsername: 'unlinked_user',
        displayName: 'Unlinked',
        message: 'Should be blocked',
      })
      .expect(403);
  });

  it('supports news CRUD, bot config updates, and token revocation on logout', async () => {
    const newsRes = await request(app)
      .post('/api/admin/news')
      .set('Authorization', `Bearer ${adminToken}`)
      .send({
        title: 'Season 1 Launch',
        summary: 'Welcome to Vespera SMP on Paper 26.1.2!',
        content: 'Full patch notes and launch weekend event schedule.',
        category: 'event',
        isPinned: true,
        isPublished: true,
      })
      .expect(201);

    const slug = newsRes.body.post.slug;
    const publicNews = await request(app).get('/api/public/news').expect(200);
    expect(publicNews.body.posts.some((p: { slug: string }) => p.slug === slug)).toBe(true);

    await request(app).get(`/api/public/news/${slug}`).expect(200);

    await request(app)
      .delete(`/api/admin/news/${newsRes.body.post.id}`)
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);

    // Logout revokes existing JWT via token_version
    await request(app)
      .post('/api/auth/logout')
      .set('Authorization', `Bearer ${normalToken}`)
      .expect(200);

    await request(app)
      .get('/api/me')
      .set('Authorization', `Bearer ${normalToken}`)
      .expect(401);
  });
});
