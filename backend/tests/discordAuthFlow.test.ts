import http from 'node:http';
import type { AddressInfo } from 'node:net';
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest';
import request from 'supertest';
import WebSocket from 'ws';
import { createApp } from '../src/app.js';
import { loadEnv } from '../src/config/env.js';
import { createDatabase, type Database } from '../src/db/client.js';
import { runMigrations } from '../src/db/migrations.js';
import { seedDatabase } from '../src/db/seed.js';

function waitForWsEvent(ws: WebSocket, targetType: string, timeoutMs = 4000): Promise<Record<string, unknown>> {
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

describe('Discord Authentication, Role Verification, and Secure DM Unlink Flows', () => {
  let db: Database;
  let server: http.Server;
  let mojangServer: http.Server;
  let hub: ReturnType<typeof createApp>['hub'];
  let services: ReturnType<typeof createApp>['services'];
  let baseUrl = '';
  let wsBase = '';
  let mojangUrl = '';

  const mcUuidRaw = '880e8400e29b41d4a716446655440099';
  const mcUuidNorm = '880e8400-e29b-41d4-a716-446655440099';
  const mcUsername = 'VesperaTester';
  let expectedChallengeId = '';

  const realFetch = globalThis.fetch;
  let mockDiscordUser = {
    id: '444444444444444444',
    username: 'vespera_player',
    global_name: 'Vespera Player',
    avatar: 'abc123avatar',
  };

  beforeAll(async () => {
    // Local mock Mojang sessionserver
    mojangServer = http.createServer((req, res) => {
      const u = new URL(req.url || '/', 'http://127.0.0.1');
      if (u.pathname === '/session/minecraft/hasJoined') {
        const username = u.searchParams.get('username');
        const serverId = u.searchParams.get('serverId');
        if (username === mcUsername && expectedChallengeId && serverId === expectedChallengeId) {
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ id: mcUuidRaw, name: mcUsername }));
          return;
        }
        res.writeHead(204);
        res.end();
        return;
      }
      res.writeHead(404);
      res.end();
    });

    await new Promise<void>((resolve) => mojangServer.listen(0, '127.0.0.1', () => resolve()));
    const mojangAddr = mojangServer.address() as AddressInfo;
    mojangUrl = `http://127.0.0.1:${mojangAddr.port}`;

    // Stub Discord OAuth2 REST calls while delegating local/Mojang calls to realFetch
    vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input instanceof URL ? input.toString() : input.url;
      if (url === 'https://discord.com/api/v10/oauth2/token') {
        return new Response(
          JSON.stringify({ access_token: 'dc-access-tok', token_type: 'Bearer', expires_in: 3600, scope: 'identify' }),
          { status: 200, headers: { 'Content-Type': 'application/json' } }
        );
      }
      if (url === 'https://discord.com/api/v10/users/@me') {
        return new Response(JSON.stringify(mockDiscordUser), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      return realFetch(input, init);
    });

    const env = loadEnv({
      NODE_ENV: 'test',
      DATABASE_URL: ':memory:',
      JWT_SECRET: 'test-jwt-secret-key-minimum-32-characters',
      PLUGIN_API_KEY: 'auth-test-plugin-key',
      BOT_API_KEY: 'auth-test-bot-key',
      DISCORD_CLIENT_ID: '123456789012345678',
      DISCORD_CLIENT_SECRET: 'test-discord-client-secret',
      DISCORD_REDIRECT_URI: 'http://localhost:4000/api/auth/discord/callback',
      DISCORD_GUILD_ID: '999888777666555444',
      DISCORD_REQUIRED_ROLE_IDS: '777111222333444555',
      MOJANG_SESSION_URL: mojangUrl,
    });

    db = await createDatabase(':memory:');
    await runMigrations(db);
    await seedDatabase(db, env);
    const created = createApp({ db, env });
    hub = created.hub;
    services = created.services;
    server = http.createServer(created.app);
    server.on('upgrade', (req, socket, head) => hub.handleUpgrade(req, socket, head));
    await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', () => resolve()));
    const addr = server.address() as AddressInfo;
    baseUrl = `http://127.0.0.1:${addr.port}`;
    wsBase = `ws://127.0.0.1:${addr.port}`;
  });

  afterAll(async () => {
    vi.unstubAllGlobals();
    hub.close();
    await new Promise<void>((resolve) => server.close(() => resolve()));
    await new Promise<void>((resolve) => mojangServer.close(() => resolve()));
    await db.close();
  });

  it('completes Fabric Mod OAuth2 + Mojang proof, binds MC UUID, and rejects replay/conflict', async () => {
    const startRes = await request(baseUrl)
      .post('/api/auth/client/start')
      .send({ callbackPort: 45123, username: mcUsername })
      .expect(200);

    expect(startRes.body.transactionId).toBeTruthy();
    expect(startRes.body.challengeId).toMatch(/^[0-9a-f]{40}$/);
    expect(startRes.body.authorizeUrl).toContain('https://discord.com/api/oauth2/authorize');

    expectedChallengeId = startRes.body.challengeId;
    const oauthUrl = new URL(startRes.body.authorizeUrl);
    const state = oauthUrl.searchParams.get('state')!;

    // Submit Mojang proof (backend queries local mock Mojang sessionserver)
    const proofRes = await request(baseUrl)
      .post('/api/auth/client/mc-proof')
      .send({
        transactionId: startRes.body.transactionId,
        pollSecret: startRes.body.pollSecret,
        username: mcUsername,
      })
      .expect(200);
    expect(proofRes.body.verified).toBe(true);
    expect(proofRes.body.uuid).toBe(mcUuidNorm);

    // Simulate Discord OAuth2 callback redirect -> local loopback URL
    const cbRes = await request(baseUrl)
      .get(`/api/auth/discord/callback?code=discord-oauth-code&state=${encodeURIComponent(state)}`)
      .expect(302);

    const redirectLoc = new URL(cbRes.headers.location);
    expect(redirectLoc.hostname).toBe('127.0.0.1');
    expect(redirectLoc.port).toBe('45123');
    const exchangeCode = redirectLoc.searchParams.get('code')!;
    expect(exchangeCode).toBeTruthy();

    // Exchange single-use code for JWT
    const exchangeRes = await request(baseUrl)
      .post('/api/auth/client/exchange')
      .send({
        transactionId: startRes.body.transactionId,
        code: exchangeCode,
        pollSecret: startRes.body.pollSecret,
      })
      .expect(200);

    const jwt = exchangeRes.body.token as string;
    expect(jwt).toBeTruthy();

    // Replay of the same exchange code must fail
    await request(baseUrl)
      .post('/api/auth/client/exchange')
      .send({
        transactionId: startRes.body.transactionId,
        code: exchangeCode,
        pollSecret: startRes.body.pollSecret,
      })
      .expect(401);

    // Client account endpoint returns linked MC + Discord info
    const accountRes = await request(baseUrl)
      .get('/api/client/account')
      .set('Authorization', `Bearer ${jwt}`)
      .expect(200);

    expect(accountRes.body.linked).toBe(true);
    expect(accountRes.body.linkingStatus).toBe('LINKED');
    expect(accountRes.body.minecraft.uuid).toBe(mcUuidNorm);
    expect(accountRes.body.minecraft.username).toBe(mcUsername);
    expect(accountRes.body.user.discordUsername).toBe('vespera_player');

    // Another Discord user trying to bind the same MC UUID must fail with MC_ALREADY_LINKED
    mockDiscordUser = {
      id: '555555555555555555',
      username: 'other_discord_user',
      global_name: 'Other User',
      avatar: null,
    };
    const start2 = await request(baseUrl)
      .post('/api/auth/client/start')
      .send({ callbackPort: 45124, username: mcUsername })
      .expect(200);
    expectedChallengeId = start2.body.challengeId;
    const state2 = new URL(start2.body.authorizeUrl).searchParams.get('state')!;
    await request(baseUrl)
      .post('/api/auth/client/mc-proof')
      .send({ transactionId: start2.body.transactionId, pollSecret: start2.body.pollSecret, username: mcUsername })
      .expect(200);
    const cb2 = await request(baseUrl)
      .get(`/api/auth/discord/callback?code=dc-code-2&state=${encodeURIComponent(state2)}`)
      .expect(302);
    expect(new URL(cb2.headers.location).searchParams.get('error')).toBe('MC_ALREADY_LINKED');
  });

  it('enforces Paper join role checks, live role revocation, and secure 5-min DM unlink', async () => {
    const pluginKey = 'auth-test-plugin-key';
    const botKey = 'auth-test-bot-key';

    // Unlinked player is denied immediately
    const unlinkedJoin = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({ uuid: '990e8400-e29b-41d4-a716-446655440011', username: 'UnlinkedGuy' })
      .expect(200);
    expect(unlinkedJoin.body.authorized).toBe(false);
    expect(unlinkedJoin.body.reason).toBe('NOT_LINKED');

    // Linked player when Discord bot is offline -> SERVICE_UNAVAILABLE (fail-closed)
    const botOfflineJoin = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({ uuid: mcUuidNorm, username: mcUsername })
      .expect(200);
    expect(botOfflineJoin.body.authorized).toBe(false);
    expect(botOfflineJoin.body.reason).toBe('SERVICE_UNAVAILABLE');

    // Connect Bot and Plugin WebSockets
    const pluginWs = new WebSocket(`${wsBase}/ws/plugin`, { headers: { 'X-Plugin-Key': pluginKey } });
    const botWs = new WebSocket(`${wsBase}/ws/bot`, { headers: { 'X-Bot-Key': botKey } });
    await Promise.all([waitForWsEvent(pluginWs, 'connected'), waitForWsEvent(botWs, 'connected')]);

    // Simulate Bot responding to bot:check_member_roles with dynamic role state
    let botResponseState = { inGuild: false, roleIds: [] as string[] };
    botWs.on('message', (raw) => {
      const msg = JSON.parse(raw.toString('utf8')) as { type: string; payload: Record<string, string> };
      if (msg.type === 'bot:check_member_roles') {
        void realFetch(`${baseUrl}/api/bot/role-check-result`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'X-Bot-Key': botKey },
          body: JSON.stringify({
            requestId: msg.payload.requestId,
            discordId: msg.payload.discordId,
            guildId: msg.payload.guildId,
            inGuild: botResponseState.inGuild,
            roleIds: botResponseState.roleIds,
          }),
        });
      }
    });

    // 1. Not in Discord guild
    botResponseState = { inGuild: false, roleIds: [] };
    const notGuildRes = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({ uuid: mcUuidNorm, username: mcUsername })
      .expect(200);
    expect(notGuildRes.body.authorized).toBe(false);
    expect(notGuildRes.body.reason).toBe('NOT_IN_GUILD');

    // 2. In guild, missing required role
    botResponseState = { inGuild: true, roleIds: ['111000111000111000'] };
    const missingRoleRes = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({ uuid: mcUuidNorm, username: mcUsername })
      .expect(200);
    expect(missingRoleRes.body.authorized).toBe(false);
    expect(missingRoleRes.body.reason).toBe('MISSING_ROLE');

    // 3. In guild with required role -> AUTHORIZED
    botResponseState = { inGuild: true, roleIds: ['777111222333444555'] };
    const okJoinRes = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({ uuid: mcUuidNorm, username: mcUsername })
      .expect(200);
    expect(okJoinRes.body.authorized).toBe(true);
    expect(okJoinRes.body.reason).toBe('AUTHORIZED');

    // 4. Live role removal while online pushes auth:member_updated to Plugin WS
    const pluginUpdatePromise = waitForWsEvent(pluginWs, 'auth:member_updated');
    await request(baseUrl)
      .post('/api/bot/member-state')
      .set('X-Bot-Key', botKey)
      .send({
        discordId: '444444444444444444',
        guildId: '999888777666555444',
        inGuild: true,
        roleIds: [],
      })
      .expect(200);
    const memberUpdated = await pluginUpdatePromise;
    expect(memberUpdated.playerUuid).toBe(mcUuidNorm);
    expect(memberUpdated.authorized).toBe(false);
    expect(memberUpdated.reason).toBe('MISSING_ROLE');

    // 5. Secure DM Unlink Flow
    const ownerRow = await db.queryOne<{ id: string }>('SELECT id FROM users WHERE discord_id = ?', ['444444444444444444']);
    const ownerUser = await db.queryOne<any>('SELECT * FROM users WHERE id = ?', [ownerRow!.id]);
    // Re-issue token via DB user for client unlink request
    const { token: ownerJwt } = await (async () => {
      const start = await request(baseUrl)
        .post('/api/auth/client/start')
        .send({ callbackPort: 45125, username: mcUsername })
        .expect(200);
      mockDiscordUser = {
        id: ownerUser.discord_id,
        username: ownerUser.discord_username,
        global_name: ownerUser.discord_global_name,
        avatar: ownerUser.discord_avatar,
      };
      const st = new URL(start.body.authorizeUrl).searchParams.get('state')!;
      const cb = await request(baseUrl)
        .get(`/api/auth/discord/callback?code=dc-code-3&state=${encodeURIComponent(st)}`)
        .expect(302);
      const exCode = new URL(cb.headers.location).searchParams.get('code')!;
      const ex = await request(baseUrl)
        .post('/api/auth/client/exchange')
        .send({ transactionId: start.body.transactionId, code: exCode, pollSecret: start.body.pollSecret })
        .expect(200);
      return { token: ex.body.token as string };
    })();

    const dmEventPromise = waitForWsEvent(botWs, 'unlink:send_dm');
    const unlinkReq = await request(baseUrl)
      .post('/api/client/unlink/request')
      .set('Authorization', `Bearer ${ownerJwt}`)
      .expect(200);
    expect(unlinkReq.body.status).toBe('pending');

    const dmPayload = await dmEventPromise;
    const dmCode = String(dmPayload.code);
    expect(dmCode).toMatch(/^[A-Z0-9]{4}-[A-Z0-9]{4}$/);

    // Another user cannot confirm someone else's unlink code
    await request(baseUrl)
      .post('/api/bot/unlink/confirm')
      .set('X-Bot-Key', botKey)
      .send({ discordId: '555555555555555555', code: dmCode })
      .expect(404);

    // Wrong code fails cleanly
    await request(baseUrl)
      .post('/api/bot/unlink/confirm')
      .set('X-Bot-Key', botKey)
      .send({ discordId: '444444444444444444', code: 'ZZZZ-ZZZZ' })
      .expect(400);

    // Owner confirms with real code -> unlinks, invalidates JWT, notifies Plugin WS
    const pluginRevokedPromise = waitForWsEvent(pluginWs, 'link:revoked');
    const confirmRes = await request(baseUrl)
      .post('/api/bot/unlink/confirm')
      .set('X-Bot-Key', botKey)
      .send({ discordId: '444444444444444444', code: dmCode })
      .expect(200);
    expect(confirmRes.body.ok).toBe(true);
    expect(confirmRes.body.playerUuid).toBe(mcUuidNorm);

    const revokedEvt = await pluginRevokedPromise;
    expect(revokedEvt.playerUuid).toBe(mcUuidNorm);

    // Previous JWT is now revoked (token_version incremented)
    await request(baseUrl)
      .get('/api/client/account')
      .set('Authorization', `Bearer ${ownerJwt}`)
      .expect(401);

    // Unlink status endpoint still confirms completion cleanly for the Mod UI
    const unlinkStatus = await request(baseUrl)
      .post('/api/client/unlink/status')
      .send({ transactionId: unlinkReq.body.transactionId, txSecret: unlinkReq.body.txSecret })
      .expect(200);
    expect(unlinkStatus.body.status).toBe('completed');

    // Replay of used unlink code is rejected
    await request(baseUrl)
      .post('/api/bot/unlink/confirm')
      .set('X-Bot-Key', botKey)
      .send({ discordId: '444444444444444444', code: dmCode, transactionId: unlinkReq.body.transactionId })
      .expect(400);

    pluginWs.close();
    botWs.close();
  });

  it('enforces ALL role match mode, account refresh, and expired/max-attempt unlink states', async () => {
    const pluginKey = 'auth-test-plugin-key';
    const botKey = 'auth-test-bot-key';

    // Re-link player via client OAuth2 + Mojang proof
    mockDiscordUser = {
      id: '444444444444444444',
      username: 'vespera_player',
      global_name: 'Vespera Player',
      avatar: 'abc123avatar',
    };
    const start = await request(baseUrl)
      .post('/api/auth/client/start')
      .send({ callbackPort: 45126, username: mcUsername })
      .expect(200);
    expectedChallengeId = start.body.challengeId;
    await request(baseUrl)
      .post('/api/auth/client/mc-proof')
      .send({ transactionId: start.body.transactionId, pollSecret: start.body.pollSecret, username: mcUsername })
      .expect(200);
    const st = new URL(start.body.authorizeUrl).searchParams.get('state')!;
    const cb = await request(baseUrl)
      .get(`/api/auth/discord/callback?code=dc-code-4&state=${encodeURIComponent(st)}`)
      .expect(302);
    const exCode = new URL(cb.headers.location).searchParams.get('code')!;
    const ex = await request(baseUrl)
      .post('/api/auth/client/exchange')
      .send({ transactionId: start.body.transactionId, code: exCode, pollSecret: start.body.pollSecret })
      .expect(200);
    const jwt = ex.body.token as string;

    const botWs = new WebSocket(`${wsBase}/ws/bot`, { headers: { 'X-Bot-Key': botKey } });
    await waitForWsEvent(botWs, 'connected');

    let heldRoles = ['111111111111111111'];
    botWs.on('message', (raw) => {
      const msg = JSON.parse(raw.toString('utf8')) as { type: string; payload: Record<string, string> };
      if (msg.type === 'bot:check_member_roles') {
        void realFetch(`${baseUrl}/api/bot/role-check-result`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'X-Bot-Key': botKey },
          body: JSON.stringify({
            requestId: msg.payload.requestId,
            discordId: msg.payload.discordId,
            guildId: msg.payload.guildId,
            inGuild: true,
            roleIds: heldRoles,
          }),
        });
      }
    });

    // ALL mode with 2 roles when player only holds 1 -> MISSING_ROLE
    const partialRes = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({
        uuid: mcUuidNorm,
        username: mcUsername,
        requiredRoleIds: ['111111111111111111', '222222222222222222'],
        roleMatchMode: 'all',
      })
      .expect(200);
    expect(partialRes.body.authorized).toBe(false);
    expect(partialRes.body.reason).toBe('MISSING_ROLE');

    // Give both roles -> AUTHORIZED
    heldRoles = ['111111111111111111', '222222222222222222'];
    const allRes = await request(baseUrl)
      .post('/api/plugin/auth/verify-join')
      .set('X-Plugin-Key', pluginKey)
      .send({
        uuid: mcUuidNorm,
        username: mcUsername,
        requiredRoleIds: ['111111111111111111', '222222222222222222'],
        roleMatchMode: 'all',
      })
      .expect(200);
    expect(allRes.body.authorized).toBe(true);

    // Refresh account endpoint performs live check when bot is online
    heldRoles = ['777111222333444555'];
    const refreshRes = await request(baseUrl)
      .post('/api/client/account/refresh')
      .set('Authorization', `Bearer ${jwt}`)
      .expect(200);
    expect(refreshRes.body.refresh.liveRefreshed).toBe(true);
    expect(refreshRes.body.verificationStatus).toBe('verified');

    // Expired unlink code transitions to expired
    const unlinkReq = await request(baseUrl)
      .post('/api/client/unlink/request')
      .set('Authorization', `Bearer ${jwt}`)
      .expect(200);
    await db.execute('UPDATE unlink_transactions SET expires_at = ? WHERE id = ?', [
      new Date(Date.now() - 60_000).toISOString(),
      unlinkReq.body.transactionId,
    ]);
    const expiredStatus = await request(baseUrl)
      .post('/api/client/unlink/status')
      .send({ transactionId: unlinkReq.body.transactionId, txSecret: unlinkReq.body.txSecret })
      .expect(200);
    expect(expiredStatus.body.status).toBe('expired');

    // Max invalid attempts cancels transaction
    const unlinkReq2 = await request(baseUrl)
      .post('/api/client/unlink/request')
      .set('Authorization', `Bearer ${jwt}`)
      .expect(200);
    for (let i = 0; i < 5; i++) {
      await request(baseUrl)
        .post('/api/bot/unlink/confirm')
        .set('X-Bot-Key', botKey)
        .send({ discordId: '444444444444444444', code: 'AAAA-BBBB' })
        .expect(400);
    }
    const cancelledStatus = await request(baseUrl)
      .post('/api/client/unlink/status')
      .send({ transactionId: unlinkReq2.body.transactionId, txSecret: unlinkReq2.body.txSecret })
      .expect(200);
    expect(cancelledStatus.body.status).toBe('cancelled');

    botWs.close();
  });

  it('allows authenticated unlinked client to link offline profile directly via POST /api/client/link', async () => {
    const user = await services.authService.upsertUserFromDiscord({
      id: '555555555555555555',
      username: 'offline_builder',
      global_name: 'OfflineBuilder',
      avatar: null,
    });
    const jwt = services.authService.issueSession(user).token;

    const before = await request(baseUrl)
      .get('/api/client/account')
      .set('Authorization', `Bearer ${jwt}`)
      .expect(200);
    expect(before.body.linkingStatus).toBe('UNLINKED');

    // Link using offlineMode=true; backend computes Paper OfflinePlayer:<username> UUID
    const linked = await request(baseUrl)
      .post('/api/client/link')
      .set('Authorization', `Bearer ${jwt}`)
      .send({
        uuid: '00000000-0000-0000-0000-000000000000',
        username: 'Wi_zzy',
        offlineMode: true,
      })
      .expect(200);

    expect(linked.body.linkingStatus).toBe('LINKED');
    expect(linked.body.linkedVia).toBe('fabric_client_offline');
    expect(linked.body.minecraft.username).toBe('Wi_zzy');
    expect(linked.body.minecraft.uuid).toBe('e8b16697-8bd5-3111-8ef4-71e4361e7b38');

    // Another Discord account cannot hijack the same offline Minecraft profile
    const other = await services.authService.upsertUserFromDiscord({
      id: '666666666666666666',
      username: 'other_user',
      global_name: 'OtherUser',
      avatar: null,
    });
    const otherJwt = services.authService.issueSession(other).token;

    await request(baseUrl)
      .post('/api/client/link')
      .set('Authorization', `Bearer ${otherJwt}`)
      .send({
        uuid: 'e8b16697-8bd5-3111-8ef4-71e4361e7b38',
        username: 'Wi_zzy',
        offlineMode: true,
      })
      .expect(409);
  });
});
