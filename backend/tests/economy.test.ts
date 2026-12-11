import crypto from 'node:crypto';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import request from 'supertest';
import { createApp } from '../src/app.js';
import { loadEnv } from '../src/config/env.js';
import { createDatabase, type Database } from '../src/db/client.js';
import { runMigrations } from '../src/db/migrations.js';
import { seedDatabase } from '../src/db/seed.js';

describe('RealityRP Economy System & Existing Database Integration', () => {
  let db: Database;
  let app: ReturnType<typeof createApp>['app'];
  let hub: ReturnType<typeof createApp>['hub'];

  const env = loadEnv({
    NODE_ENV: 'test',
    DATABASE_URL: ':memory:',
    JWT_SECRET: 'test-jwt-secret-key-minimum-32-characters',
    PLUGIN_API_KEY: 'test-plugin-secret-key',
    BOT_API_KEY: 'test-bot-secret-key',
    HEARTBEAT_TIMEOUT_SECONDS: '30',
  });

  const aliceUuid = '11111111-1111-4111-8111-111111111111';
  const bobUuid = '22222222-2222-4222-8222-222222222222';
  const legacyUuid = '33333333-3333-4333-8333-333333333333';

  beforeAll(async () => {
    db = await createDatabase(':memory:');
    await runMigrations(db);
    await seedDatabase(db, env);
    const created = createApp({ db, env });
    app = created.app;
    hub = created.hub;

    // Seed an existing player record via join route (simulating pre-economy player)
    await request(app)
      .post('/api/plugin/players/join')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: legacyUuid,
        username: 'LegacyMiner',
        world: 'world',
        playersOnline: 1,
        maxPlayers: 20,
      })
      .expect(200);
  });

  afterAll(async () => {
    hub.close();
    await db.close();
  });

  it('requires valid plugin authentication for economy endpoints', async () => {
    await request(app)
      .post('/api/plugin/economy/account')
      .send({ uuid: aliceUuid, username: 'Alice' })
      .expect(401);
  });

  it('initializes starting balance once and persists across repeated account syncs', async () => {
    const first = await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: aliceUuid,
        username: 'Alice',
        startingWalletCents: 100000, // $1,000.00
        startingBankCents: 250000,   // $2,500.00
      })
      .expect(200);

    expect(first.body.walletCents).toBe(100000);
    expect(first.body.bankCents).toBe(250000);

    // Subsequent syncs must NOT overwrite or add starting balance again
    const second = await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: aliceUuid,
        username: 'Alice',
        startingWalletCents: 500000,
        startingBankCents: 500000,
      })
      .expect(200);

    expect(second.body.walletCents).toBe(100000);
    expect(second.body.bankCents).toBe(250000);
  });

  it('preserves existing player data while initializing economy columns on first sync', async () => {
    const res = await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: legacyUuid,
        username: 'LegacyMiner',
        startingWalletCents: 50000,
        startingBankCents: 0,
      })
      .expect(200);

    expect(res.body.username).toBe('LegacyMiner');
    expect(res.body.walletCents).toBe(50000);
    expect(res.body.bankCents).toBe(0);

    const dbRow = await db.queryOne<{ username: string; is_online: number; wallet_cents: number }>(
      'SELECT username, is_online, wallet_cents FROM players WHERE uuid = ?',
      [legacyUuid]
    );
    expect(dbRow).toEqual({
      username: 'LegacyMiner',
      is_online: 1,
      wallet_cents: 50000,
    });
  });

  it('handles deposit and withdraw atomically, validates bounds, and deduplicates idempotency keys', async () => {
    const txId = crypto.randomUUID();
    const dep1 = await request(app)
      .post('/api/plugin/economy/deposit')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: aliceUuid,
        username: 'Alice',
        amountCents: 40000,
        transactionId: txId,
      })
      .expect(200);

    expect(dep1.body.walletCents).toBe(60000);
    expect(dep1.body.bankCents).toBe(290000);
    expect(dep1.body.duplicate).toBe(false);

    // Replay same transactionId -> no double charge
    const depDup = await request(app)
      .post('/api/plugin/economy/deposit')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: aliceUuid,
        username: 'Alice',
        amountCents: 40000,
        transactionId: txId,
      })
      .expect(200);

    expect(depDup.body.walletCents).toBe(60000);
    expect(depDup.body.bankCents).toBe(290000);
    expect(depDup.body.duplicate).toBe(true);

    // Withdraw back $150.00
    const wd = await request(app)
      .post('/api/plugin/economy/withdraw')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: aliceUuid,
        username: 'Alice',
        amountCents: 15000,
        transactionId: crypto.randomUUID(),
      })
      .expect(200);

    expect(wd.body.walletCents).toBe(75000);
    expect(wd.body.bankCents).toBe(275000);

    // Reject negative, zero, and overdraft
    await request(app)
      .post('/api/plugin/economy/deposit')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: aliceUuid, username: 'Alice', amountCents: -100 })
      .expect(400);

    await request(app)
      .post('/api/plugin/economy/withdraw')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: aliceUuid, username: 'Alice', amountCents: 0 })
      .expect(400);

    await request(app)
      .post('/api/plugin/economy/deposit')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: aliceUuid, username: 'Alice', amountCents: 99999999 })
      .expect(400);

    await request(app)
      .post('/api/plugin/economy/withdraw')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: aliceUuid, username: 'Alice', amountCents: 99999999 })
      .expect(400);
  });

  it('transfers funds safely between players and prevents self-pay, unknown recipients, and double-spend races', async () => {
    await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: bobUuid,
        username: 'Bob',
        startingWalletCents: 10000,
        startingBankCents: 0,
      })
      .expect(200);

    // Valid transfer by username (case-insensitive)
    const payRes = await request(app)
      .post('/api/plugin/economy/pay')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        fromUuid: aliceUuid,
        fromUsername: 'Alice',
        targetIdentifier: 'bob',
        amountCents: 25000,
        transactionId: crypto.randomUUID(),
      })
      .expect(200);

    expect(payRes.body.sender.walletCents).toBe(50000);
    expect(payRes.body.recipient.walletCents).toBe(35000);

    // Reject self-payment
    await request(app)
      .post('/api/plugin/economy/pay')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        fromUuid: aliceUuid,
        fromUsername: 'Alice',
        targetIdentifier: 'Alice',
        amountCents: 1000,
      })
      .expect(400);

    // Reject unknown recipient
    await request(app)
      .post('/api/plugin/economy/pay')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        fromUuid: aliceUuid,
        fromUsername: 'Alice',
        targetIdentifier: 'GhostPlayer99',
        amountCents: 1000,
      })
      .expect(404);

    // Concurrent race-condition check: Bob has 35000 cents; 5 concurrent 20000-cent payments must allow at most 1
    const attempts = await Promise.all(
      Array.from({ length: 5 }, () =>
        request(app)
          .post('/api/plugin/economy/pay')
          .set('X-Plugin-Key', env.PLUGIN_API_KEY)
          .send({
            fromUuid: bobUuid,
            fromUsername: 'Bob',
            targetIdentifier: 'Alice',
            amountCents: 20000,
            transactionId: crypto.randomUUID(),
          })
      )
    );

    const successes = attempts.filter((r) => r.status === 200);
    const failures = attempts.filter((r) => r.status === 400);
    expect(successes.length).toBe(1);
    expect(failures.length).toBe(4);

    const bobAfter = await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: bobUuid, username: 'Bob' })
      .expect(200);
    expect(bobAfter.body.walletCents).toBe(15000);

    const aliceAfter = await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: aliceUuid, username: 'Alice' })
      .expect(200);
    expect(aliceAfter.body.walletCents).toBe(70000);

    // Verify ledger rows exist and did not corrupt totals
    const txCount = await db.queryOne<{ count: number }>(
      'SELECT COUNT(*) AS count FROM economy_transactions'
    );
    expect(Number(txCount?.count ?? 0)).toBeGreaterThanOrEqual(4);
  });
});
