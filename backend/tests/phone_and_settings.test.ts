import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import request from 'supertest';
import { createApp } from '../src/app.js';
import { loadEnv } from '../src/config/env.js';
import { createDatabase, type Database } from '../src/db/client.js';
import { runMigrations } from '../src/db/migrations.js';
import { seedDatabase } from '../src/db/seed.js';

describe('RealityRP v2 Smartphone, Contacts, Messaging, Groups, Calls, Settings & Updates', () => {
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
    HEARTBEAT_TIMEOUT_SECONDS: '30',
  });

  const aliceUuid = '11111111-1111-4111-8111-111111111111';
  const bobUuid = '22222222-2222-4222-8222-222222222222';
  const charlieUuid = '33333333-3333-4333-8333-333333333333';

  let aliceCharId = '';
  let bobCharId = '';
  let charlieCharId = '';
  let aliceNumber = '';
  let bobNumber = '';
  let charlieNumber = '';
  let dmConvId = '';
  let groupConvId = '';
  let contactId = '';
  let callId = '';

  const appearance = {
    modelType: 'classic',
    skinTone: 'fair',
    hairStyle: 'short_fade',
    hairColor: 'black',
    eyeColor: 'blue',
  };

  const clothing = {
    tshirt: { id: 'classic_tee', color: 'blue' },
    hoodie: { id: 'none', color: 'black' },
    jacket: { id: 'none', color: 'black' },
    pants: { id: 'slim_jeans', color: 'black' },
    shorts: { id: 'none', color: 'black' },
    shoes: { id: 'street_sneakers', color: 'white' },
    accessories: { id: 'none', color: 'black' },
  };

  async function createTestCharacter(uuid: string, username: string, first: string, last: string, gender: 'male' | 'female') {
    const res = await request(app)
      .post('/api/plugin/characters/create')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: uuid,
        username,
        slotIndex: 1,
        firstName: first,
        lastName: last,
        age: 25,
        gender,
        nationality: 'American',
        birthMonth: 5,
        birthDay: 14,
        appearance,
        clothing,
      })
      .expect(201);
    return res.body.character as { characterId: string; phoneNumber: string; identityNumber: string };
  }

  beforeAll(async () => {
    db = await createDatabase(':memory:');
    await runMigrations(db);
    await seedDatabase(db, env);
    const created = createApp({ db, env });
    app = created.app;
    hub = created.hub;
    services = created.services;

    const alice = await createTestCharacter(aliceUuid, 'AliceRP', 'Alice', 'Mercer', 'female');
    const bob = await createTestCharacter(bobUuid, 'BobRP', 'Robert', 'Stone', 'male');
    const charlie = await createTestCharacter(charlieUuid, 'CharlieRP', 'Charlie', 'Vega', 'male');

    aliceCharId = alice.characterId;
    aliceNumber = alice.phoneNumber;
    bobCharId = bob.characterId;
    bobNumber = bob.phoneNumber;
    charlieCharId = charlie.characterId;
    charlieNumber = charlie.phoneNumber;
  });

  afterAll(async () => {
    hub.close();
    await db.close();
  });

  it('assigns unique RealityRP phone numbers and identity numbers to characters', () => {
    expect(aliceNumber).toMatch(/^555-\d{3}-\d{4}$/);
    expect(bobNumber).toMatch(/^555-\d{3}-\d{4}$/);
    expect(charlieNumber).toMatch(/^555-\d{3}-\d{4}$/);
    expect(new Set([aliceNumber, bobNumber, charlieNumber]).size).toBe(3);
  });

  it('validates and persists character contacts (upsert, rename, delete) with ownership checks', async () => {
    // Reject non-existent phone number
    await request(app)
      .post('/api/plugin/phone/contacts')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        contactName: 'Ghost',
        phoneNumber: '555-999-9999',
      })
      .expect(404);

    // Save Bob in Alice's contacts
    const saveRes = await request(app)
      .post('/api/plugin/phone/contacts')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        contactName: 'Bobby S.',
        phoneNumber: bobNumber,
      })
      .expect(200);
    contactId = saveRes.body.contact.id;
    expect(saveRes.body.contact.contactName).toBe('Bobby S.');

    // Upsert rename same number
    const renameRes = await request(app)
      .post('/api/plugin/phone/contacts')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        contactName: 'Bob Work',
        phoneNumber: bobNumber,
      })
      .expect(200);
    expect(renameRes.body.contact.contactName).toBe('Bob Work');

    // Bob cannot read Alice's snapshot
    await request(app)
      .get(`/api/plugin/phone/${bobUuid}/${aliceCharId}/snapshot`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(403);

    // Save & delete Charlie contact
    const c2 = await request(app)
      .post('/api/plugin/phone/contacts')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        contactName: 'Temp',
        phoneNumber: charlieNumber,
      })
      .expect(200);

    await request(app)
      .post('/api/plugin/phone/contacts/delete')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        contactId: c2.body.contact.id,
      })
      .expect(200);

    const snap = await request(app)
      .get(`/api/plugin/phone/${aliceUuid}/${aliceCharId}/snapshot`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(snap.body.contacts).toHaveLength(1);
    expect(snap.body.contacts[0].id).toBe(contactId);
    expect(snap.body.contacts[0].contactName).toBe('Bob Work');
  });

  it('handles private DM messages, unread counts, and fetching', async () => {
    const dmRes = await request(app)
      .post('/api/plugin/phone/conversations/dm')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        targetPhoneNumber: bobNumber,
        channelApp: 'messages',
      })
      .expect(200);
    dmConvId = dmRes.body.conversation.id;

    // Alice sends DM to Bob
    const sendRes = await request(app)
      .post('/api/plugin/phone/messages/send')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        conversationId: dmConvId,
        body: 'Meet me at City Hall in 5 mins.',
      })
      .expect(200);
    expect(sendRes.body.recipientUuids).toContain(bobUuid);

    // Bob sees 1 unread before opening
    const bobSnapBefore = await request(app)
      .get(`/api/plugin/phone/${bobUuid}/${bobCharId}/snapshot`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    const bobConv = bobSnapBefore.body.conversations.find((c: { id: string }) => c.id === dmConvId);
    expect(bobConv.unreadCount).toBe(1);

    // Bob fetches messages -> unread resets
    const msgsRes = await request(app)
      .get(`/api/plugin/phone/${bobUuid}/${bobCharId}/conversations/${dmConvId}/messages`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(msgsRes.body.messages).toHaveLength(1);
    expect(msgsRes.body.messages[0].body).toBe('Meet me at City Hall in 5 mins.');

    // Charlie (non-member) is forbidden from reading or sending to this DM
    await request(app)
      .get(`/api/plugin/phone/${charlieUuid}/${charlieCharId}/conversations/${dmConvId}/messages`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(403);
    await request(app)
      .post('/api/plugin/phone/messages/send')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: charlieUuid,
        characterId: charlieCharId,
        conversationId: dmConvId,
        body: 'Sneaking in',
      })
      .expect(403);
  });

  it('creates group & Discord RP conversations, enforces owner permissions, add/remove/leave', async () => {
    const grpRes = await request(app)
      .post('/api/plugin/phone/conversations/group')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        title: 'LSPD Dispatch',
        channelApp: 'discord_rp',
        memberPhoneNumbers: [bobNumber],
      })
      .expect(200);
    groupConvId = grpRes.body.conversation.id;
    expect(grpRes.body.conversation.channelApp).toBe('discord_rp');
    expect(grpRes.body.conversation.members).toHaveLength(2);

    // Non-owner Bob cannot add members
    await request(app)
      .post('/api/plugin/phone/conversations/group/add-member')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: bobUuid,
        characterId: bobCharId,
        conversationId: groupConvId,
        targetPhoneNumber: charlieNumber,
      })
      .expect(403);

    // Owner Alice adds Charlie
    const addRes = await request(app)
      .post('/api/plugin/phone/conversations/group/add-member')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        conversationId: groupConvId,
        targetPhoneNumber: charlieNumber,
      })
      .expect(200);
    expect(addRes.body.ok).toBe(true);
    expect(addRes.body.recipientUuids).toContain(charlieUuid);

    const snapAfterAdd = await request(app)
      .get(`/api/plugin/phone/${aliceUuid}/${aliceCharId}/snapshot`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(snapAfterAdd.body.conversations.find((c: { id: string }) => c.id === groupConvId).members).toHaveLength(3);

    // Owner Alice removes Bob
    const remRes = await request(app)
      .post('/api/plugin/phone/conversations/group/remove-member')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        conversationId: groupConvId,
        targetCharacterId: bobCharId,
      })
      .expect(200);
    expect(remRes.body.ok).toBe(true);

    const snapAfterRem = await request(app)
      .get(`/api/plugin/phone/${aliceUuid}/${aliceCharId}/snapshot`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(snapAfterRem.body.conversations.find((c: { id: string }) => c.id === groupConvId).members).toHaveLength(2);

    // Charlie leaves group cleanly
    await request(app)
      .post('/api/plugin/phone/conversations/group/leave')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: charlieUuid,
        characterId: charlieCharId,
        conversationId: groupConvId,
      })
      .expect(200);
  });

  it('tracks voice call lifecycle and history with validation', async () => {
    // Reject self-dial
    await request(app)
      .post('/api/plugin/phone/calls/start')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        targetPhoneNumber: aliceNumber,
      })
      .expect(400);

    // Alice calls Bob
    const startRes = await request(app)
      .post('/api/plugin/phone/calls/start')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        playerUuid: aliceUuid,
        characterId: aliceCharId,
        targetPhoneNumber: bobNumber,
      })
      .expect(200);
    callId = startRes.body.callId;
    expect(startRes.body.receiver.playerUuid).toBe(bobUuid);

    // Bob answers, then call ends after 42 seconds
    await request(app)
      .post('/api/plugin/phone/calls/status')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        callId,
        actorUuid: bobUuid,
        status: 'active',
        durationSeconds: 0,
      })
      .expect(200);

    await request(app)
      .post('/api/plugin/phone/calls/status')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        callId,
        actorUuid: aliceUuid,
        status: 'ended',
        durationSeconds: 42,
      })
      .expect(200);

    const aliceSnap = await request(app)
      .get(`/api/plugin/phone/${aliceUuid}/${aliceCharId}/snapshot`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(aliceSnap.body.calls).toHaveLength(1);
    expect(aliceSnap.body.calls[0].status).toBe('ended');
    expect(aliceSnap.body.calls[0].durationSeconds).toBe(42);
  });

  it('persists player settings and serves real server updates', async () => {
    await request(app)
      .post(`/api/plugin/settings/${aliceUuid}`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .send({
        username: 'AliceRP',
        settings: {
          client: {
            uiScale: 1.1,
            uiOpacity: 0.85,
            phoneTheme: 'ice_cyan',
            micMuted: false,
          },
          hud: {
            chatScale: 1.05,
            chatOpacity: 0.78,
          },
        },
      })
      .expect(200);

    const getRes = await request(app)
      .get(`/api/plugin/settings/${aliceUuid}`)
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(getRes.body.settings.client.phoneTheme).toBe('ice_cyan');
    expect(getRes.body.settings.hud.chatScale).toBe(1.05);

    const staff = await services.authService.upsertUserFromDiscord({
      id: '999999999999999999',
      username: 'reality_staff',
      global_name: 'RealityRP Staff',
      avatar: null,
    });
    await services.newsService.create(
      {
        title: 'RealityRP v2 Smartphone & UI Update',
        summary: 'Blue UI overhaul, voice calls, and custom chat.',
        content: 'Full release notes for RealityRP v2.',
        category: 'update',
        isPinned: true,
        isPublished: true,
      },
      { id: staff.id, name: staff.discord_username }
    );

    const updatesRes = await request(app)
      .get('/api/plugin/updates')
      .set('X-Plugin-Key', env.PLUGIN_API_KEY)
      .expect(200);
    expect(Array.isArray(updatesRes.body.updates)).toBe(true);
    expect(updatesRes.body.updates.length).toBeGreaterThan(0);
    expect(updatesRes.body.updates[0].title).toBe('RealityRP v2 Smartphone & UI Update');
  });
});
