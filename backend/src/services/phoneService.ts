import crypto from 'node:crypto';
import type { Database, DbExecutor } from '../db/client.js';
import { normalizeUuid } from '../utils/crypto.js';
import { BadRequestError, ForbiddenError, NotFoundError } from '../utils/errors.js';
import type { ActivityService } from './activityService.js';

export type ChannelApp = 'messages' | 'discord_rp';

interface CharacterSummaryRow {
  id: string;
  player_uuid: string;
  first_name: string;
  last_name: string;
  phone_number: string | null;
  status: string;
}

export function normalizePhoneNumber(raw: string): string {
  const digits = raw.replace(/\D/g, '');
  if (digits.length === 10) {
    return `${digits.slice(0, 3)}-${digits.slice(3, 6)}-${digits.slice(6, 10)}`;
  }
  return raw.trim();
}

export class PhoneService {
  constructor(
    private readonly db: Database,
    private readonly activity: ActivityService
  ) {}

  async getSnapshot(playerUuidRaw: string, characterId: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    const contacts = await this.listContactsInternal(this.db, owner.id);
    const conversations = await this.listConversationsInternal(this.db, owner.id);
    const calls = await this.listCallsInternal(this.db, owner.id, 30);
    const directory = await this.listDirectoryInternal(this.db, owner.id);

    return {
      characterId: owner.id,
      phoneNumber: owner.phone_number,
      fullName: `${owner.first_name} ${owner.last_name}`,
      contacts,
      conversations,
      calls,
      directory,
    };
  }

  async upsertContact(
    playerUuidRaw: string,
    characterId: string,
    input: { contactName: string; phoneNumber: string }
  ) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    const cleanName = input.contactName.trim().replace(/\s+/g, ' ');
    if (cleanName.length < 1 || cleanName.length > 32) {
      throw new BadRequestError('Contact name must be 1-32 characters.', 'INVALID_CONTACT_NAME');
    }
    const cleanNumber = normalizePhoneNumber(input.phoneNumber);
    const target = await this.db.queryOne<CharacterSummaryRow>(
      `SELECT id, player_uuid, first_name, last_name, phone_number, status
       FROM characters WHERE phone_number = ? AND status = 'active'`,
      [cleanNumber]
    );
    if (!target) {
      throw new NotFoundError('No active citizen owns that phone number.', 'PHONE_NUMBER_NOT_FOUND');
    }
    if (target.id === owner.id) {
      throw new BadRequestError('You cannot add your own phone number as a contact.', 'SELF_CONTACT');
    }

    const now = new Date().toISOString();
    return this.db.transaction(async (tx) => {
      const existing = await tx.queryOne<{ id: string }>(
        'SELECT id FROM character_contacts WHERE owner_character_id = ? AND phone_number = ?',
        [owner.id, cleanNumber]
      );
      if (existing) {
        await tx.execute(
          'UPDATE character_contacts SET contact_name = ?, updated_at = ? WHERE id = ?',
          [cleanName, now, existing.id]
        );
        return {
          id: existing.id,
          contactName: cleanName,
          phoneNumber: cleanNumber,
          updatedAt: now,
        };
      }
      const id = crypto.randomUUID();
      await tx.execute(
        `INSERT INTO character_contacts (id, owner_character_id, contact_name, phone_number, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?)`,
        [id, owner.id, cleanName, cleanNumber, now, now]
      );
      return {
        id,
        contactName: cleanName,
        phoneNumber: cleanNumber,
        updatedAt: now,
      };
    });
  }

  async deleteContact(playerUuidRaw: string, characterId: string, contactId: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    const res = await this.db.execute(
      'DELETE FROM character_contacts WHERE id = ? AND owner_character_id = ?',
      [contactId, owner.id]
    );
    if (res.changes === 0) {
      throw new NotFoundError('Contact not found.', 'CONTACT_NOT_FOUND');
    }
    return { deleted: true };
  }

  async startOrGetDm(
    playerUuidRaw: string,
    characterId: string,
    input: { targetPhoneNumber?: string; targetCharacterId?: string; channelApp?: ChannelApp }
  ) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    const channelApp: ChannelApp = input.channelApp === 'discord_rp' ? 'discord_rp' : 'messages';

    let target: CharacterSummaryRow | null = null;
    if (input.targetCharacterId) {
      target = await this.db.queryOne<CharacterSummaryRow>(
        `SELECT id, player_uuid, first_name, last_name, phone_number, status FROM characters WHERE id = ? AND status = 'active'`,
        [input.targetCharacterId]
      );
    } else if (input.targetPhoneNumber) {
      const num = normalizePhoneNumber(input.targetPhoneNumber);
      target = await this.db.queryOne<CharacterSummaryRow>(
        `SELECT id, player_uuid, first_name, last_name, phone_number, status FROM characters WHERE phone_number = ? AND status = 'active'`,
        [num]
      );
    }

    if (!target) {
      throw new NotFoundError('Recipient character or phone number not found.', 'RECIPIENT_NOT_FOUND');
    }
    if (target.id === owner.id) {
      throw new BadRequestError('You cannot start a conversation with yourself.', 'SELF_CONVERSATION');
    }

    const now = new Date().toISOString();
    const convId = await this.db.transaction(async (tx) => {
      const existing = await tx.queryOne<{ id: string }>(
        `SELECT pc.id
         FROM phone_conversations pc
         JOIN phone_conversation_members m1 ON m1.conversation_id = pc.id AND m1.character_id = ?
         JOIN phone_conversation_members m2 ON m2.conversation_id = pc.id AND m2.character_id = ?
         WHERE pc.kind = 'dm' AND pc.channel_app = ?
         LIMIT 1`,
        [owner.id, target!.id, channelApp]
      );
      if (existing) return existing.id;

      const id = crypto.randomUUID();
      await tx.execute(
        `INSERT INTO phone_conversations (id, kind, channel_app, title, created_by_character_id, created_at, updated_at)
         VALUES (?, 'dm', ?, NULL, ?, ?, ?)`,
        [id, channelApp, owner.id, now, now]
      );
      await tx.execute(
        `INSERT INTO phone_conversation_members (conversation_id, character_id, role, last_read_at, joined_at)
         VALUES (?, ?, 'member', ?, ?)`,
        [id, owner.id, now, now]
      );
      await tx.execute(
        `INSERT INTO phone_conversation_members (conversation_id, character_id, role, last_read_at, joined_at)
         VALUES (?, ?, 'member', NULL, ?)`,
        [id, target!.id, now]
      );
      return id;
    });

    const conversations = await this.listConversationsInternal(this.db, owner.id);
    const conv = conversations.find((c) => c.id === convId) ?? null;
    const messages = await this.getMessages(playerUuid, owner.id, convId, 50);
    return { conversation: conv, messages: messages.messages };
  }

  async createGroup(
    playerUuidRaw: string,
    characterId: string,
    input: {
      title: string;
      channelApp?: ChannelApp;
      memberPhoneNumbers?: string[];
      memberCharacterIds?: string[];
    }
  ) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    const title = input.title.trim().replace(/\s+/g, ' ');
    if (title.length < 2 || title.length > 40) {
      throw new BadRequestError('Group name must be 2-40 characters.', 'INVALID_GROUP_NAME');
    }
    const channelApp: ChannelApp = input.channelApp === 'discord_rp' ? 'discord_rp' : 'messages';
    const now = new Date().toISOString();

    const memberIds = new Set<string>([owner.id]);
    for (const rawNum of input.memberPhoneNumbers ?? []) {
      const norm = normalizePhoneNumber(rawNum);
      const found = await this.db.queryOne<{ id: string }>(
        `SELECT id FROM characters WHERE phone_number = ? AND status = 'active'`,
        [norm]
      );
      if (found) memberIds.add(found.id);
    }
    for (const cid of input.memberCharacterIds ?? []) {
      const found = await this.db.queryOne<{ id: string }>(
        `SELECT id FROM characters WHERE id = ? AND status = 'active'`,
        [cid]
      );
      if (found) memberIds.add(found.id);
    }

    const convId = crypto.randomUUID();
    await this.db.transaction(async (tx) => {
      await tx.execute(
        `INSERT INTO phone_conversations (id, kind, channel_app, title, created_by_character_id, created_at, updated_at)
         VALUES (?, 'group', ?, ?, ?, ?, ?)`,
        [convId, channelApp, title, owner.id, now, now]
      );
      for (const mid of memberIds) {
        await tx.execute(
          `INSERT INTO phone_conversation_members (conversation_id, character_id, role, last_read_at, joined_at)
           VALUES (?, ?, ?, ?, ?)`,
          [convId, mid, mid === owner.id ? 'owner' : 'member', mid === owner.id ? now : null, now]
        );
      }
    });

    const conversations = await this.listConversationsInternal(this.db, owner.id);
    const recipientUuids = await this.getConversationMemberPlayerUuids(this.db, convId);
    return {
      conversation: conversations.find((c) => c.id === convId) ?? null,
      recipientUuids,
    };
  }

  async addGroupMember(
    playerUuidRaw: string,
    characterId: string,
    conversationId: string,
    identifier: { phoneNumber?: string; characterId?: string }
  ) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    await this.requireConversationRole(this.db, conversationId, owner.id, true);

    const target = identifier.characterId
      ? await this.db.queryOne<CharacterSummaryRow>(
          `SELECT id, player_uuid, first_name, last_name, phone_number, status FROM characters WHERE id = ? AND status = 'active'`,
          [identifier.characterId]
        )
      : await this.db.queryOne<CharacterSummaryRow>(
          `SELECT id, player_uuid, first_name, last_name, phone_number, status FROM characters WHERE phone_number = ? AND status = 'active'`,
          [normalizePhoneNumber(identifier.phoneNumber ?? '')]
        );
    if (!target) {
      throw new NotFoundError('Target citizen not found.', 'RECIPIENT_NOT_FOUND');
    }

    const now = new Date().toISOString();
    const existing = await this.db.queryOne<{ character_id: string }>(
      'SELECT character_id FROM phone_conversation_members WHERE conversation_id = ? AND character_id = ?',
      [conversationId, target.id]
    );
    if (!existing) {
      await this.db.execute(
        `INSERT INTO phone_conversation_members (conversation_id, character_id, role, last_read_at, joined_at)
         VALUES (?, ?, 'member', NULL, ?)`,
        [conversationId, target.id, now]
      );
      await this.db.execute('UPDATE phone_conversations SET updated_at = ? WHERE id = ?', [now, conversationId]);
    }
    const recipientUuids = await this.getConversationMemberPlayerUuids(this.db, conversationId);
    return { ok: true, recipientUuids };
  }

  async removeGroupMember(
    playerUuidRaw: string,
    characterId: string,
    conversationId: string,
    targetCharacterId: string
  ) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    await this.requireConversationRole(this.db, conversationId, owner.id, true);

    if (targetCharacterId === owner.id) {
      return this.leaveGroup(playerUuid, characterId, conversationId);
    }
    const recipientUuids = await this.getConversationMemberPlayerUuids(this.db, conversationId);
    await this.db.execute(
      'DELETE FROM phone_conversation_members WHERE conversation_id = ? AND character_id = ?',
      [conversationId, targetCharacterId]
    );
    return { ok: true, recipientUuids };
  }

  async leaveGroup(playerUuidRaw: string, characterId: string, conversationId: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    await this.requireConversationRole(this.db, conversationId, owner.id, false);
    const recipientUuids = await this.getConversationMemberPlayerUuids(this.db, conversationId);

    await this.db.transaction(async (tx) => {
      await tx.execute(
        'DELETE FROM phone_conversation_members WHERE conversation_id = ? AND character_id = ?',
        [conversationId, owner.id]
      );
      const remaining = await tx.query<{ character_id: string }>(
        'SELECT character_id FROM phone_conversation_members WHERE conversation_id = ? ORDER BY joined_at ASC',
        [conversationId]
      );
      if (remaining.length === 0) {
        await tx.execute('DELETE FROM phone_conversations WHERE id = ?', [conversationId]);
      } else {
        await tx.execute(
          `UPDATE phone_conversation_members SET role = 'owner' WHERE conversation_id = ? AND character_id = ?`,
          [conversationId, remaining[0].character_id]
        );
      }
    });
    return { ok: true, recipientUuids };
  }

  async getMessages(playerUuidRaw: string, characterId: string, conversationId: string, limit = 60) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    await this.requireConversationRole(this.db, conversationId, owner.id, false);

    const now = new Date().toISOString();
    await this.db.execute(
      'UPDATE phone_conversation_members SET last_read_at = ? WHERE conversation_id = ? AND character_id = ?',
      [now, conversationId, owner.id]
    );

    const rows = await this.db.query<{
      id: string;
      conversation_id: string;
      sender_character_id: string;
      body: string;
      created_at: string;
      first_name: string;
      last_name: string;
      phone_number: string | null;
    }>(
      `SELECT pm.id, pm.conversation_id, pm.sender_character_id, pm.body, pm.created_at,
              c.first_name, c.last_name, c.phone_number
       FROM phone_messages pm
       JOIN characters c ON c.id = pm.sender_character_id
       WHERE pm.conversation_id = ?
       ORDER BY pm.created_at DESC
       LIMIT ?`,
      [conversationId, Math.max(1, Math.min(limit, 100))]
    );

    rows.reverse();
    return {
      conversationId,
      messages: rows.map((r) => ({
        id: r.id,
        conversationId: r.conversation_id,
        senderCharacterId: r.sender_character_id,
        senderName: `${r.first_name} ${r.last_name}`,
        senderPhoneNumber: r.phone_number,
        body: r.body,
        createdAt: r.created_at,
      })),
    };
  }

  async sendMessage(playerUuidRaw: string, characterId: string, conversationId: string, rawBody: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const owner = await this.requireOwnedCharacter(this.db, playerUuid, characterId);
    await this.requireConversationRole(this.db, conversationId, owner.id, false);

    const body = rawBody.trim();
    if (body.length < 1 || body.length > 500) {
      throw new BadRequestError('Message must be 1-500 characters.', 'INVALID_MESSAGE');
    }

    const now = new Date().toISOString();
    const messageId = crypto.randomUUID();
    await this.db.transaction(async (tx) => {
      await tx.execute(
        `INSERT INTO phone_messages (id, conversation_id, sender_character_id, body, created_at)
         VALUES (?, ?, ?, ?, ?)`,
        [messageId, conversationId, owner.id, body, now]
      );
      await tx.execute('UPDATE phone_conversations SET updated_at = ? WHERE id = ?', [now, conversationId]);
      await tx.execute(
        'UPDATE phone_conversation_members SET last_read_at = ? WHERE conversation_id = ? AND character_id = ?',
        [now, conversationId, owner.id]
      );
    });

    const recipientUuids = await this.getConversationMemberPlayerUuids(this.db, conversationId);
    return {
      message: {
        id: messageId,
        conversationId,
        senderCharacterId: owner.id,
        senderName: `${owner.first_name} ${owner.last_name}`,
        senderPhoneNumber: owner.phone_number,
        body,
        createdAt: now,
      },
      recipientUuids,
    };
  }

  async startCall(playerUuidRaw: string, callerCharId: string, targetPhoneNumberRaw: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const caller = await this.requireOwnedCharacter(this.db, playerUuid, callerCharId);
    const targetNum = normalizePhoneNumber(targetPhoneNumberRaw);
    const receiver = await this.db.queryOne<CharacterSummaryRow>(
      `SELECT id, player_uuid, first_name, last_name, phone_number, status
       FROM characters WHERE phone_number = ? AND status = 'active'`,
      [targetNum]
    );
    if (!receiver || !receiver.phone_number) {
      throw new NotFoundError('The dialed phone number is not in service.', 'PHONE_NUMBER_NOT_FOUND');
    }
    if (receiver.id === caller.id) {
      throw new BadRequestError('You cannot call your own phone number.', 'SELF_CALL');
    }

    const callId = crypto.randomUUID();
    const now = new Date().toISOString();
    await this.db.execute(
      `INSERT INTO phone_calls (
        id, caller_character_id, receiver_character_id, caller_number, receiver_number,
        status, started_at, answered_at, ended_at, duration_seconds
      ) VALUES (?, ?, ?, ?, ?, 'ringing', ?, NULL, NULL, 0)`,
      [callId, caller.id, receiver.id, caller.phone_number ?? '', receiver.phone_number, now]
    );

    return {
      callId,
      caller: {
        characterId: caller.id,
        playerUuid: caller.player_uuid,
        fullName: `${caller.first_name} ${caller.last_name}`,
        phoneNumber: caller.phone_number,
      },
      receiver: {
        characterId: receiver.id,
        playerUuid: receiver.player_uuid,
        fullName: `${receiver.first_name} ${receiver.last_name}`,
        phoneNumber: receiver.phone_number,
      },
      startedAt: now,
    };
  }

  async updateCallStatus(
    callId: string,
    actorUuidRaw: string,
    status: 'active' | 'declined' | 'missed' | 'ended',
    durationSeconds?: number
  ) {
    const actorUuid = normalizeUuid(actorUuidRaw);
    const row = await this.db.queryOne<{
      id: string;
      caller_character_id: string;
      receiver_character_id: string;
      status: string;
      answered_at: string | null;
    }>('SELECT id, caller_character_id, receiver_character_id, status, answered_at FROM phone_calls WHERE id = ?', [
      callId,
    ]);
    if (!row) {
      throw new NotFoundError('Call record not found.', 'CALL_NOT_FOUND');
    }

    const actorOwn = await this.db.queryOne<{ id: string }>(
      'SELECT id FROM characters WHERE player_uuid = ? AND (id = ? OR id = ?)',
      [actorUuid, row.caller_character_id, row.receiver_character_id]
    );
    if (!actorOwn) {
      throw new ForbiddenError('You are not a participant in this call.', 'CALL_ACCESS_DENIED');
    }

    const now = new Date().toISOString();
    if (status === 'active') {
      await this.db.execute(
        `UPDATE phone_calls SET status = 'active', answered_at = COALESCE(answered_at, ?) WHERE id = ?`,
        [now, callId]
      );
    } else {
      const dur = Math.max(0, Math.floor(durationSeconds ?? 0));
      await this.db.execute(
        `UPDATE phone_calls SET status = ?, ended_at = ?, duration_seconds = ? WHERE id = ?`,
        [status, now, dur, callId]
      );
    }
    return { ok: true, callId, status };
  }

  async getPlayerSettings(playerUuidRaw: string) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const row = await this.db.queryOne<{ settings_json: string; updated_at: string }>(
      'SELECT settings_json, updated_at FROM player_settings WHERE player_uuid = ?',
      [playerUuid]
    );
    if (!row) {
      return { playerUuid, settings: {}, updatedAt: null };
    }
    try {
      return {
        playerUuid,
        settings: JSON.parse(row.settings_json) as Record<string, unknown>,
        updatedAt: row.updated_at,
      };
    } catch {
      return { playerUuid, settings: {}, updatedAt: row.updated_at };
    }
  }

  async savePlayerSettings(playerUuidRaw: string, username: string, settings: Record<string, unknown>) {
    const playerUuid = normalizeUuid(playerUuidRaw);
    const now = new Date().toISOString();
    const json = JSON.stringify(settings);

    await this.db.transaction(async (tx) => {
      const p = await tx.queryOne<{ uuid: string }>('SELECT uuid FROM players WHERE uuid = ?', [playerUuid]);
      if (!p) {
        await tx.execute(
          `INSERT INTO players (uuid, username, first_join, last_seen, is_online, updated_at)
           VALUES (?, ?, ?, ?, 0, ?)`,
          [playerUuid, username || playerUuid, now, now, now]
        );
      }

      const existing = await tx.queryOne<{ player_uuid: string }>(
        'SELECT player_uuid FROM player_settings WHERE player_uuid = ?',
        [playerUuid]
      );
      if (existing) {
        await tx.execute(
          'UPDATE player_settings SET settings_json = ?, updated_at = ? WHERE player_uuid = ?',
          [json, now, playerUuid]
        );
      } else {
        await tx.execute(
          'INSERT INTO player_settings (player_uuid, settings_json, updated_at) VALUES (?, ?, ?)',
          [playerUuid, json, now]
        );
      }
    });

    await this.activity.log({
      source: 'plugin',
      eventType: 'settings_saved',
      message: `Saved persistent client settings for ${username || playerUuid}`,
      metadata: { playerUuid },
    });

    return { ok: true, updatedAt: now };
  }

  private async requireOwnedCharacter(
    exec: DbExecutor,
    playerUuid: string,
    characterId: string
  ): Promise<CharacterSummaryRow> {
    const row = await exec.queryOne<CharacterSummaryRow>(
      `SELECT id, player_uuid, first_name, last_name, phone_number, status
       FROM characters WHERE id = ?`,
      [characterId]
    );
    if (!row) throw new NotFoundError('Character not found.', 'CHARACTER_NOT_FOUND');
    if (row.player_uuid !== playerUuid) {
      throw new ForbiddenError('You do not own this character.', 'CHARACTER_OWNERSHIP_DENIED');
    }
    if (row.status !== 'active') {
      throw new ForbiddenError('Character is not active.', 'CHARACTER_INACTIVE');
    }
    return row;
  }

  private async requireConversationRole(
    exec: DbExecutor,
    conversationId: string,
    characterId: string,
    requireOwner: boolean
  ) {
    const conv = await exec.queryOne<{ id: string; kind: string }>(
      'SELECT id, kind FROM phone_conversations WHERE id = ?',
      [conversationId]
    );
    if (!conv) throw new NotFoundError('Conversation not found.', 'CONVERSATION_NOT_FOUND');

    const mem = await exec.queryOne<{ role: string }>(
      'SELECT role FROM phone_conversation_members WHERE conversation_id = ? AND character_id = ?',
      [conversationId, characterId]
    );
    if (!mem) {
      throw new ForbiddenError('You are not a member of this conversation.', 'NOT_CONVERSATION_MEMBER');
    }
    if (requireOwner && conv.kind === 'group' && mem.role !== 'owner') {
      throw new ForbiddenError('Only the group owner can manage members.', 'GROUP_OWNER_REQUIRED');
    }
    return { conv, role: mem.role };
  }

  private async listContactsInternal(exec: DbExecutor, ownerCharId: string) {
    const rows = await exec.query<{
      id: string;
      contact_name: string;
      phone_number: string;
      updated_at: string;
      target_char_id: string | null;
      first_name: string | null;
      last_name: string | null;
    }>(
      `SELECT cc.id, cc.contact_name, cc.phone_number, cc.updated_at,
              c.id AS target_char_id, c.first_name, c.last_name
       FROM character_contacts cc
       LEFT JOIN characters c ON c.phone_number = cc.phone_number AND c.status = 'active'
       WHERE cc.owner_character_id = ?
       ORDER BY LOWER(cc.contact_name) ASC`,
      [ownerCharId]
    );
    return rows.map((r) => ({
      id: r.id,
      contactName: r.contact_name,
      phoneNumber: r.phone_number,
      targetCharacterId: r.target_char_id,
      citizenName: r.first_name && r.last_name ? `${r.first_name} ${r.last_name}` : null,
      updatedAt: r.updated_at,
    }));
  }

  private async listConversationsInternal(exec: DbExecutor, ownerCharId: string) {
    const convs = await exec.query<{
      id: string;
      kind: string;
      channel_app: string;
      title: string | null;
      updated_at: string;
      last_read_at: string | null;
      my_role: string;
    }>(
      `SELECT pc.id, pc.kind, pc.channel_app, pc.title, pc.updated_at,
              pcm.last_read_at, pcm.role AS my_role
       FROM phone_conversations pc
       JOIN phone_conversation_members pcm ON pcm.conversation_id = pc.id
       WHERE pcm.character_id = ?
       ORDER BY pc.updated_at DESC
       LIMIT 60`,
      [ownerCharId]
    );

    const out = [];
    for (const c of convs) {
      const members = await exec.query<{
        character_id: string;
        role: string;
        first_name: string;
        last_name: string;
        phone_number: string | null;
        is_online: number;
      }>(
        `SELECT m.character_id, m.role, ch.first_name, ch.last_name, ch.phone_number, p.is_online
         FROM phone_conversation_members m
         JOIN characters ch ON ch.id = m.character_id
         JOIN players p ON p.uuid = ch.player_uuid
         WHERE m.conversation_id = ?`,
        [c.id]
      );
      const lastMsg = await exec.queryOne<{
        id: string;
        sender_character_id: string;
        body: string;
        created_at: string;
      }>(
        `SELECT id, sender_character_id, body, created_at
         FROM phone_messages
         WHERE conversation_id = ?
         ORDER BY created_at DESC LIMIT 1`,
        [c.id]
      );
      const unreadRow = c.last_read_at
        ? await exec.queryOne<{ cnt: number }>(
            `SELECT COUNT(*) AS cnt FROM phone_messages
             WHERE conversation_id = ? AND sender_character_id != ? AND created_at > ?`,
            [c.id, ownerCharId, c.last_read_at]
          )
        : await exec.queryOne<{ cnt: number }>(
            `SELECT COUNT(*) AS cnt FROM phone_messages
             WHERE conversation_id = ? AND sender_character_id != ?`,
            [c.id, ownerCharId]
          );

      out.push({
        id: c.id,
        kind: c.kind,
        channelApp: c.channel_app,
        title: c.title,
        myRole: c.my_role,
        updatedAt: c.updated_at,
        unreadCount: Number(unreadRow?.cnt ?? 0),
        lastMessage: lastMsg
          ? {
              id: lastMsg.id,
              senderCharacterId: lastMsg.sender_character_id,
              body: lastMsg.body,
              createdAt: lastMsg.created_at,
            }
          : null,
        members: members.map((m) => ({
          characterId: m.character_id,
          role: m.role,
          fullName: `${m.first_name} ${m.last_name}`,
          phoneNumber: m.phone_number,
          online: Boolean(m.is_online),
        })),
      });
    }
    return out;
  }

  private async listCallsInternal(exec: DbExecutor, ownerCharId: string, limit: number) {
    const rows = await exec.query<{
      id: string;
      caller_character_id: string;
      receiver_character_id: string;
      caller_number: string;
      receiver_number: string;
      status: string;
      started_at: string;
      answered_at: string | null;
      ended_at: string | null;
      duration_seconds: number;
      caller_first: string;
      caller_last: string;
      receiver_first: string;
      receiver_last: string;
    }>(
      `SELECT pc.*,
              c1.first_name AS caller_first, c1.last_name AS caller_last,
              c2.first_name AS receiver_first, c2.last_name AS receiver_last
       FROM phone_calls pc
       JOIN characters c1 ON c1.id = pc.caller_character_id
       JOIN characters c2 ON c2.id = pc.receiver_character_id
       WHERE pc.caller_character_id = ? OR pc.receiver_character_id = ?
       ORDER BY pc.started_at DESC
       LIMIT ?`,
      [ownerCharId, ownerCharId, limit]
    );
    return rows.map((r) => ({
      id: r.id,
      direction: r.caller_character_id === ownerCharId ? 'outgoing' : 'incoming',
      otherCharacterId: r.caller_character_id === ownerCharId ? r.receiver_character_id : r.caller_character_id,
      otherName:
        r.caller_character_id === ownerCharId
          ? `${r.receiver_first} ${r.receiver_last}`
          : `${r.caller_first} ${r.caller_last}`,
      otherNumber: r.caller_character_id === ownerCharId ? r.receiver_number : r.caller_number,
      status: r.status,
      startedAt: r.started_at,
      answeredAt: r.answered_at,
      endedAt: r.ended_at,
      durationSeconds: Number(r.duration_seconds ?? 0),
    }));
  }

  private async listDirectoryInternal(exec: DbExecutor, ownerCharId: string) {
    const rows = await exec.query<{
      id: string;
      first_name: string;
      last_name: string;
      phone_number: string | null;
      is_online: number;
    }>(
      `SELECT c.id, c.first_name, c.last_name, c.phone_number, p.is_online
       FROM characters c
       JOIN players p ON p.uuid = c.player_uuid
       WHERE c.status = 'active' AND c.id != ? AND c.phone_number IS NOT NULL
       ORDER BY p.is_online DESC, c.first_name ASC
       LIMIT 60`,
      [ownerCharId]
    );
    return rows.map((r) => ({
      characterId: r.id,
      fullName: `${r.first_name} ${r.last_name}`,
      phoneNumber: r.phone_number,
      online: Boolean(r.is_online),
    }));
  }

  private async getConversationMemberPlayerUuids(exec: DbExecutor, conversationId: string): Promise<string[]> {
    const rows = await exec.query<{ player_uuid: string }>(
      `SELECT c.player_uuid
       FROM phone_conversation_members m
       JOIN characters c ON c.id = m.character_id
       WHERE m.conversation_id = ?`,
      [conversationId]
    );
    return rows.map((r) => r.player_uuid);
  }
}
