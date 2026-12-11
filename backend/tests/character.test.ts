import crypto from 'node:crypto';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import request from 'supertest';
import { createApp } from '../src/app.js';
import { loadEnv } from '../src/config/env.js';
import { createDatabase, type Database } from '../src/db/client.js';
import { runMigrations } from '../src/db/migrations.js';
import { seedDatabase } from '../src/db/seed.js';

describe('RealityRP Character Creation, Slot Locking, Ownership & RP Data Isolation', () => {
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

  const aliceUuid = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  const bobUuid = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
  const charlieUuid = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc';

  let aliceCharId = '';
  let bobCharId = '';

  const validAppearance = {
    modelType: 'classic',
    skinTone: 'medium',
    hairStyle: 'short_fade',
    hairColor: 'dark_brown',
    eyeColor: 'brown',
  };

  const validClothing = {
    tshirt: { id: 'classic_tee', color: 'red' },
    hoodie: { id: 'none', color: 'black' },
    jacket: { id: 'bomber_jacket', color: 'black' },
    pants: { id: 'slim_jeans', color: 'blue' },
    shorts: { id: 'none', color: 'black' },
    shoes: { id: 'street_sneakers', color: 'white' },
    accessories: { id: 'wristwatch', color: 'silver' },
  };

  beforeAll(async () => {
    db = await createDatabase(':memory:');
    await runMigrations(db);
    await seedDatabase(db, env);
    const created = createApp({ db, env });
    app = created.app;
    hub = created.hub;
  });

  afterAll(async () => {
    hub.close();
    await db.close();
  });

  it('rejects unauthenticated requests to character endpoints', async () => {
    await request(app).get(`/api/plugin/characters/${aliceUuid}`).expect(401);
    await request(app).post('/api/plugin/characters/create').send({}).expect(401);
    await request(app).get('/api/client/character').expect(401);
  });

  it('returns exactly 3 slots for a new player with left and right permanently locked', async () => {
    const res = await request(app)
      .get(`/api/plugin/characters/${aliceUuid}`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);

    expect(res.body.hasCharacter).toBe(false);
    expect(res.body.slots).toHaveLength(3);
    expect(res.body.slots[0]).toEqual({ slotIndex: 0, locked: true, label: 'LOCKED', character: null });
    expect(res.body.slots[1]).toEqual({ slotIndex: 1, locked: false, label: 'AVAILABLE', character: null });
    expect(res.body.slots[2]).toEqual({ slotIndex: 2, locked: true, label: 'LOCKED', character: null });
  });

  it('rejects character creation in locked left (0) and right (2) slots', async () => {
    for (const lockedSlot of [0, 2]) {
      const res = await request(app)
        .post('/api/plugin/characters/create')
        .set('X-Plugin-Key', env.PLUGIN_API_KEY)
        .send({
          playerUuid: aliceUuid,
          username: 'AliceRP',
          slotIndex: lockedSlot,
          firstName: 'Elena',
          lastName: 'Vance',
          age: 26,
          gender: 'female',
          nationality: 'Canadian',
          birthMonth: 5,
          birthDay: 14,
          appearance: validAppearance,
          clothing: validClothing,
        })
        .expect(403);

      expect(res.body.error.code).toBe('SLOT_LOCKED');
    }
  });

  it('enforces server-side identity and clothing validation', async () => {
    const invalidCases = [
      { firstName: '123Invalid', lastName: 'Vance', age: 25, gender: 'female', nationality: 'Canadian', birthMonth: 5, birthDay: 14 },
      { firstName: 'A', lastName: 'Vance', age: 25, gender: 'female', nationality: 'Canadian', birthMonth: 5, birthDay: 14 },
      { firstName: 'Elena', lastName: 'Vance', age: 15, gender: 'female', nationality: 'Canadian', birthMonth: 5, birthDay: 14 },
      { firstName: 'Elena', lastName: 'Vance', age: 25, gender: 'other', nationality: 'Canadian', birthMonth: 5, birthDay: 14 },
      { firstName: 'Elena', lastName: 'Vance', age: 25, gender: 'female', nationality: 'Atlantis', birthMonth: 5, birthDay: 14 },
      { firstName: 'Elena', lastName: 'Vance', age: 25, gender: 'female', nationality: 'Canadian', birthMonth: 2, birthDay: 30 },
      {
        firstName: 'Elena',
        lastName: 'Vance',
        age: 25,
        gender: 'female',
        nationality: 'Canadian',
        birthMonth: 5,
        birthDay: 14,
        clothing: { ...validClothing, tshirt: { id: 'classic_tee', color: 'neon_pink' } },
      },
      {
        firstName: 'Elena',
        lastName: 'Vance',
        age: 25,
        gender: 'female',
        nationality: 'Canadian',
        birthMonth: 5,
        birthDay: 14,
        clothing: { ...validClothing, tshirt: { id: 'fake_shirt', color: 'black' } },
      },
    ];

    for (const bad of invalidCases) {
      await request(app)
        .post('/api/plugin/characters/create')
        .set('X-Plugin-Key', env.PLUGIN_API_KEY)
        .send({
          playerUuid: aliceUuid,
          username: 'AliceRP',
          slotIndex: 1,
          appearance: validAppearance,
          clothing: validClothing,
          ...bad,
        })
        .expect(400);
    }
  });

  it('supports all 3 T-shirt designs x 5 colors (15 variants) and creates character in center slot only', async () => {
    const designs = ['classic_tee', 'vneck_stripe', 'pocket_crew'];
    const colors = ['black', 'red', 'blue', 'white', 'gray'];

    const createRes = await request(app)
      .post('/api/plugin/characters/create')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        username: 'AliceRP',
        slotIndex: 1,
        firstName: 'elena',
        lastName: 'vance',
        age: 26,
        gender: 'female',
        nationality: 'Canadian',
        birthMonth: 2,
        birthDay: 29,
        appearance: validAppearance,
        clothing: { ...validClothing, tshirt: { id: 'classic_tee', color: 'black' } },
        startingWalletCents: 150000,
        startingBankCents: 350000,
      })
      .expect(201);

    aliceCharId = createRes.body.character.characterId;
    expect(aliceCharId).toBeTruthy();
    expect(createRes.body.character.firstName).toBe('Elena');
    expect(createRes.body.character.lastName).toBe('Vance');
    expect(createRes.body.character.slotIndex).toBe(1);
    expect(createRes.body.character.walletCents).toBe(150000);
    expect(createRes.body.character.bankCents).toBe(350000);

    // Verify all 15 T-shirt variants pass appearance update & persist
    for (const design of designs) {
      for (const color of colors) {
        const up = await request(app)
          .post('/api/plugin/characters/appearance')
          .set('X-Plugin-Key', env.PLUGIN_API_KEY)
          .send({
            playerUuid: aliceUuid,
            characterId: aliceCharId,
            clothing: { ...validClothing, tshirt: { id: design, color } },
          })
          .expect(200);
        expect(up.body.character.clothing.tshirt).toEqual({ id: design, color });
      }
    }

    // Reconnect check: side slots remain locked, center slot has Elena Vance
    const reconnectState = await request(app)
      .get(`/api/plugin/characters/${aliceUuid}`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);

    expect(reconnectState.body.hasCharacter).toBe(true);
    expect(reconnectState.body.slots[0].locked).toBe(true);
    expect(reconnectState.body.slots[0].character).toBeNull();
    expect(reconnectState.body.slots[1].locked).toBe(false);
    expect(reconnectState.body.slots[1].character.fullName).toBe('Elena Vance');
    expect(reconnectState.body.slots[1].character.clothing.tshirt).toEqual({ id: 'pocket_crew', color: 'gray' });
    expect(reconnectState.body.slots[2].locked).toBe(true);
    expect(reconnectState.body.slots[2].character).toBeNull();
  });

  it('prevents duplicate character creation for the same account', async () => {
    const dupRes = await request(app)
      .post('/api/plugin/characters/create')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        username: 'AliceRP',
        slotIndex: 1,
        firstName: 'Second',
        lastName: 'Char',
        age: 30,
        gender: 'male',
        nationality: 'American',
        birthMonth: 7,
        birthDay: 4,
        appearance: validAppearance,
        clothing: validClothing,
      })
      .expect(409);

    expect(dupRes.body.error.code).toBe('CHARACTER_ALREADY_EXISTS');
  });

  it('prevents cross-account character selection, appearance editing, and RP state tampering', async () => {
    const createBob = await request(app)
      .post('/api/plugin/characters/create')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: bobUuid,
        username: 'BobRP',
        slotIndex: 1,
        firstName: 'Marcus',
        lastName: 'Cole',
        age: 31,
        gender: 'male',
        nationality: 'British',
        birthMonth: 11,
        birthDay: 20,
        appearance: { ...validAppearance, modelType: 'slim' },
        clothing: { ...validClothing, tshirt: { id: 'vneck_stripe', color: 'blue' } },
        startingWalletCents: 50000,
        startingBankCents: 100000,
      })
      .expect(201);

    bobCharId = createBob.body.character.characterId;

    // Bob cannot select Alice's character
    const stealSelect = await request(app)
      .post('/api/plugin/characters/select')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: bobUuid,
        username: 'BobRP',
        characterId: aliceCharId,
        slotIndex: 1,
      })
      .expect(403);
    expect(stealSelect.body.error.code).toBe('CHARACTER_OWNERSHIP_DENIED');

    // Bob cannot modify Alice's appearance
    await request(app)
      .post('/api/plugin/characters/appearance')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: bobUuid,
        characterId: aliceCharId,
        clothing: { ...validClothing, tshirt: { id: 'classic_tee', color: 'red' } },
      })
      .expect(403);

    // Bob cannot overwrite Alice's RP state
    await request(app)
      .post(`/api/plugin/characters/${bobUuid}/rp-state`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        characterId: aliceCharId,
        jobs: { current: 'Chief' },
      })
      .expect(403);

    // Charlie (no character) cannot select locked slot
    await request(app)
      .post('/api/plugin/characters/select')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: charlieUuid,
        username: 'CharlieRP',
        characterId: bobCharId,
        slotIndex: 0,
      })
      .expect(403);
  });

  it('isolates economy and RP state strictly by character_id', async () => {
    // Select Alice and Bob
    const selAlice = await request(app)
      .post('/api/plugin/characters/select')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ playerUuid: aliceUuid, username: 'AliceRP', characterId: aliceCharId, slotIndex: 1 })
      .expect(200);
    expect(selAlice.body.character.lastPlayedAt).toBeTruthy();

    await request(app)
      .post('/api/plugin/characters/select')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ playerUuid: bobUuid, username: 'BobRP', characterId: bobCharId, slotIndex: 1 })
      .expect(200);

    // Deposit on Alice's characterId
    const depAlice = await request(app)
      .post('/api/plugin/economy/deposit')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        uuid: aliceUuid,
        username: 'AliceRP',
        characterId: aliceCharId,
        amountCents: 25000,
        transactionId: crypto.randomUUID(),
      })
      .expect(200);

    expect(depAlice.body.characterId).toBe(aliceCharId);
    expect(depAlice.body.walletCents).toBe(125000);
    expect(depAlice.body.bankCents).toBe(375000);

    // Bob's character balance remains untouched
    const bobAccount = await request(app)
      .post('/api/plugin/economy/account')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({ uuid: bobUuid, username: 'BobRP', characterId: bobCharId })
      .expect(200);
    expect(bobAccount.body.walletCents).toBe(50000);
    expect(bobAccount.body.bankCents).toBe(100000);

    // Alice saves character-scoped RP state
    await request(app)
      .post(`/api/plugin/characters/${aliceUuid}/rp-state`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        characterId: aliceCharId,
        jobs: { current: 'Paramedic', rank: 3 },
        vehicles: [{ plate: 'RRP-101', model: 'Ambulance' }],
        licenses: ['driver', 'medical'],
      })
      .expect(200);

    // Verify Alice has her RP data and Bob's RP data remains empty
    const aliceActive = await request(app)
      .get(`/api/plugin/characters/${aliceUuid}/active`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(aliceActive.body.rpState.jobs).toEqual({ current: 'Paramedic', rank: 3 });
    expect(aliceActive.body.rpState.vehicles).toEqual([{ plate: 'RRP-101', model: 'Ambulance' }]);

    const bobActive = await request(app)
      .get(`/api/plugin/characters/${bobUuid}/active`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(bobActive.body.rpState.jobs).toEqual({});
    expect(bobActive.body.rpState.vehicles).toEqual([]);
  });
});
