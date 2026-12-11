import type { Database } from './client.js';
import { logger } from '../utils/logger.js';

interface Migration {
  id: string;
  upSql: string[];
}

const MIGRATIONS: Migration[] = [
  {
    id: '001_initial_schema',
    upSql: [
      `CREATE TABLE IF NOT EXISTS users (
        id TEXT PRIMARY KEY,
        discord_id TEXT NOT NULL UNIQUE,
        discord_username TEXT NOT NULL,
        discord_global_name TEXT,
        discord_avatar TEXT,
        role TEXT NOT NULL DEFAULT 'user',
        token_version INTEGER NOT NULL DEFAULT 1,
        show_profile_public INTEGER NOT NULL DEFAULT 1,
        show_discord_on_profile INTEGER NOT NULL DEFAULT 1,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_users_discord_id ON users(discord_id)`,

      `CREATE TABLE IF NOT EXISTS players (
        uuid TEXT PRIMARY KEY,
        username TEXT NOT NULL,
        first_join TEXT NOT NULL,
        last_seen TEXT NOT NULL,
        is_online INTEGER NOT NULL DEFAULT 0,
        total_playtime_seconds INTEGER NOT NULL DEFAULT 0,
        total_joins INTEGER NOT NULL DEFAULT 0,
        kills INTEGER NOT NULL DEFAULT 0,
        deaths INTEGER NOT NULL DEFAULT 0,
        blocks_broken INTEGER NOT NULL DEFAULT 0,
        blocks_placed INTEGER NOT NULL DEFAULT 0,
        mob_kills INTEGER NOT NULL DEFAULT 0,
        current_session_start TEXT,
        last_world TEXT,
        updated_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_players_username ON players(username)`,
      `CREATE INDEX IF NOT EXISTS idx_players_playtime ON players(total_playtime_seconds DESC)`,
      `CREATE INDEX IF NOT EXISTS idx_players_online ON players(is_online)`,

      `CREATE TABLE IF NOT EXISTS playtime_sessions (
        id TEXT PRIMARY KEY,
        player_uuid TEXT NOT NULL REFERENCES players(uuid) ON DELETE CASCADE,
        started_at TEXT NOT NULL,
        ended_at TEXT,
        duration_seconds INTEGER NOT NULL DEFAULT 0,
        end_reason TEXT NOT NULL DEFAULT 'active'
      )`,
      `CREATE INDEX IF NOT EXISTS idx_sessions_player ON playtime_sessions(player_uuid, started_at DESC)`,

      `CREATE TABLE IF NOT EXISTS linked_accounts (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
        player_uuid TEXT NOT NULL UNIQUE REFERENCES players(uuid) ON DELETE CASCADE,
        linked_via TEXT NOT NULL,
        verified_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_links_player_uuid ON linked_accounts(player_uuid)`,

      `CREATE TABLE IF NOT EXISTS link_codes (
        code TEXT PRIMARY KEY,
        direction TEXT NOT NULL,
        user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
        player_uuid TEXT,
        player_username TEXT,
        expires_at TEXT NOT NULL,
        used_at TEXT,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_link_codes_expires ON link_codes(expires_at)`,

      `CREATE TABLE IF NOT EXISTS server_status (
        id TEXT PRIMARY KEY,
        online INTEGER NOT NULL DEFAULT 0,
        players_online INTEGER NOT NULL DEFAULT 0,
        max_players INTEGER NOT NULL DEFAULT 20,
        version TEXT NOT NULL DEFAULT '26.1.2',
        software TEXT NOT NULL DEFAULT 'Paper',
        motd TEXT,
        tps DOUBLE PRECISION,
        uptime_seconds INTEGER NOT NULL DEFAULT 0,
        started_at TEXT,
        last_heartbeat_at TEXT,
        updated_at TEXT NOT NULL
      )`,

      `CREATE TABLE IF NOT EXISTS announcements (
        id TEXT PRIMARY KEY,
        slug TEXT NOT NULL UNIQUE,
        title TEXT NOT NULL,
        summary TEXT NOT NULL,
        content TEXT NOT NULL,
        category TEXT NOT NULL DEFAULT 'announcement',
        is_pinned INTEGER NOT NULL DEFAULT 0,
        is_published INTEGER NOT NULL DEFAULT 1,
        event_start_at TEXT,
        event_end_at TEXT,
        author_id TEXT REFERENCES users(id) ON DELETE SET NULL,
        author_name TEXT NOT NULL,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_announcements_feed ON announcements(is_published, is_pinned DESC, created_at DESC)`,

      `CREATE TABLE IF NOT EXISTS activity_logs (
        id TEXT PRIMARY KEY,
        source TEXT NOT NULL,
        level TEXT NOT NULL DEFAULT 'info',
        event_type TEXT NOT NULL,
        message TEXT NOT NULL,
        metadata_json TEXT,
        actor_id TEXT,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_activity_created ON activity_logs(created_at DESC)`,
      `CREATE INDEX IF NOT EXISTS idx_activity_level ON activity_logs(level, created_at DESC)`,

      `CREATE TABLE IF NOT EXISTS bot_config (
        key TEXT PRIMARY KEY,
        value_json TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`,

      `CREATE TABLE IF NOT EXISTS oauth_states (
        id TEXT PRIMARY KEY,
        kind TEXT NOT NULL,
        payload_json TEXT,
        expires_at TEXT NOT NULL,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_oauth_states_expires ON oauth_states(expires_at)`,
    ],
  },
  {
    id: '002_discord_auth_ecosystem',
    upSql: [
      `ALTER TABLE linked_accounts ADD COLUMN link_status TEXT NOT NULL DEFAULT 'active'`,
      `ALTER TABLE linked_accounts ADD COLUMN last_verification_status TEXT NOT NULL DEFAULT 'unknown'`,
      `ALTER TABLE linked_accounts ADD COLUMN last_verified_at TEXT`,
      `ALTER TABLE linked_accounts ADD COLUMN discord_in_guild INTEGER`,
      `ALTER TABLE linked_accounts ADD COLUMN discord_roles_json TEXT`,

      `CREATE TABLE IF NOT EXISTS client_auth_transactions (
        id TEXT PRIMARY KEY,
        oauth_state TEXT NOT NULL UNIQUE,
        challenge_id TEXT NOT NULL,
        poll_secret_hash TEXT NOT NULL,
        callback_port INTEGER NOT NULL,
        claimed_username TEXT,
        verified_mc_uuid TEXT,
        verified_mc_username TEXT,
        mc_proof_status TEXT NOT NULL DEFAULT 'pending',
        user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
        exchange_code_hash TEXT,
        status TEXT NOT NULL DEFAULT 'pending',
        error_code TEXT,
        error_message TEXT,
        expires_at TEXT NOT NULL,
        completed_at TEXT,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_client_auth_tx_expires ON client_auth_transactions(expires_at)`,

      `CREATE TABLE IF NOT EXISTS unlink_transactions (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        discord_id TEXT NOT NULL,
        player_uuid TEXT NOT NULL,
        player_username TEXT NOT NULL,
        code_hash TEXT NOT NULL,
        tx_secret_hash TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'pending',
        dm_delivered INTEGER NOT NULL DEFAULT 0,
        attempts INTEGER NOT NULL DEFAULT 0,
        last_error TEXT,
        expires_at TEXT NOT NULL,
        used_at TEXT,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_unlink_tx_user ON unlink_transactions(user_id, status)`,
      `CREATE INDEX IF NOT EXISTS idx_unlink_tx_discord ON unlink_transactions(discord_id, status)`,
    ],
  },
  {
    id: '003_realityrp_economy',
    upSql: [
      `ALTER TABLE players ADD COLUMN wallet_cents BIGINT NOT NULL DEFAULT 0`,
      `ALTER TABLE players ADD COLUMN bank_cents BIGINT NOT NULL DEFAULT 0`,
      `ALTER TABLE players ADD COLUMN economy_initialized INTEGER NOT NULL DEFAULT 0`,
      `ALTER TABLE players ADD COLUMN economy_updated_at TEXT`,

      `CREATE TABLE IF NOT EXISTS economy_transactions (
        id TEXT PRIMARY KEY,
        idempotency_key TEXT UNIQUE,
        tx_type TEXT NOT NULL,
        actor_uuid TEXT NOT NULL REFERENCES players(uuid) ON DELETE CASCADE,
        target_uuid TEXT REFERENCES players(uuid) ON DELETE SET NULL,
        amount_cents BIGINT NOT NULL,
        wallet_after_cents BIGINT NOT NULL,
        bank_after_cents BIGINT NOT NULL,
        note TEXT,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_econ_tx_actor ON economy_transactions(actor_uuid, created_at DESC)`,
    ],
  },
  {
    id: '004_realityrp_characters',
    upSql: [
      `CREATE TABLE IF NOT EXISTS characters (
        id TEXT PRIMARY KEY,
        player_uuid TEXT NOT NULL REFERENCES players(uuid) ON DELETE CASCADE,
        slot_index INTEGER NOT NULL,
        first_name TEXT NOT NULL,
        last_name TEXT NOT NULL,
        age INTEGER NOT NULL,
        gender TEXT NOT NULL,
        nationality TEXT NOT NULL,
        birth_month INTEGER NOT NULL,
        birth_day INTEGER NOT NULL,
        appearance_json TEXT NOT NULL,
        clothing_json TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'active',
        wallet_cents BIGINT NOT NULL DEFAULT 0,
        bank_cents BIGINT NOT NULL DEFAULT 0,
        economy_initialized INTEGER NOT NULL DEFAULT 1,
        economy_updated_at TEXT,
        created_at TEXT NOT NULL,
        last_played_at TEXT,
        updated_at TEXT NOT NULL
      )`,
      `CREATE UNIQUE INDEX IF NOT EXISTS idx_characters_player_slot ON characters(player_uuid, slot_index)`,
      `CREATE INDEX IF NOT EXISTS idx_characters_player_uuid ON characters(player_uuid)`,
      `CREATE INDEX IF NOT EXISTS idx_characters_status ON characters(status)`,

      `ALTER TABLE players ADD COLUMN active_character_id TEXT REFERENCES characters(id) ON DELETE SET NULL`,
      `ALTER TABLE economy_transactions ADD COLUMN character_id TEXT REFERENCES characters(id) ON DELETE CASCADE`,
      `CREATE INDEX IF NOT EXISTS idx_econ_tx_character ON economy_transactions(character_id, created_at DESC)`,

      `CREATE TABLE IF NOT EXISTS character_rp_state (
        character_id TEXT PRIMARY KEY REFERENCES characters(id) ON DELETE CASCADE,
        inventory_json TEXT NOT NULL DEFAULT '{}',
        jobs_json TEXT NOT NULL DEFAULT '{}',
        vehicles_json TEXT NOT NULL DEFAULT '[]',
        properties_json TEXT NOT NULL DEFAULT '[]',
        phone_json TEXT NOT NULL DEFAULT '{}',
        licenses_json TEXT NOT NULL DEFAULT '[]',
        skills_json TEXT NOT NULL DEFAULT '{}',
        progression_json TEXT NOT NULL DEFAULT '{}',
        history_json TEXT NOT NULL DEFAULT '[]',
        updated_at TEXT NOT NULL
      )`,
    ],
  },
  {
    id: '005_realityrp_v2_systems',
    upSql: [
      `ALTER TABLE characters ADD COLUMN phone_number TEXT`,
      `ALTER TABLE characters ADD COLUMN identity_number TEXT`,
      `CREATE UNIQUE INDEX IF NOT EXISTS idx_characters_phone_number ON characters(phone_number)`,
      `CREATE UNIQUE INDEX IF NOT EXISTS idx_characters_identity_number ON characters(identity_number)`,

      `CREATE TABLE IF NOT EXISTS character_contacts (
        id TEXT PRIMARY KEY,
        owner_character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
        contact_name TEXT NOT NULL,
        phone_number TEXT NOT NULL,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`,
      `CREATE UNIQUE INDEX IF NOT EXISTS idx_contacts_owner_phone ON character_contacts(owner_character_id, phone_number)`,
      `CREATE INDEX IF NOT EXISTS idx_contacts_owner ON character_contacts(owner_character_id)`,

      `CREATE TABLE IF NOT EXISTS phone_conversations (
        id TEXT PRIMARY KEY,
        kind TEXT NOT NULL,
        channel_app TEXT NOT NULL DEFAULT 'messages',
        title TEXT,
        created_by_character_id TEXT REFERENCES characters(id) ON DELETE SET NULL,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_phone_conv_updated ON phone_conversations(channel_app, updated_at DESC)`,

      `CREATE TABLE IF NOT EXISTS phone_conversation_members (
        conversation_id TEXT NOT NULL REFERENCES phone_conversations(id) ON DELETE CASCADE,
        character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
        role TEXT NOT NULL DEFAULT 'member',
        last_read_at TEXT,
        joined_at TEXT NOT NULL,
        PRIMARY KEY (conversation_id, character_id)
      )`,
      `CREATE INDEX IF NOT EXISTS idx_phone_members_char ON phone_conversation_members(character_id)`,

      `CREATE TABLE IF NOT EXISTS phone_messages (
        id TEXT PRIMARY KEY,
        conversation_id TEXT NOT NULL REFERENCES phone_conversations(id) ON DELETE CASCADE,
        sender_character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
        body TEXT NOT NULL,
        created_at TEXT NOT NULL
      )`,
      `CREATE INDEX IF NOT EXISTS idx_phone_messages_conv ON phone_messages(conversation_id, created_at DESC)`,

      `CREATE TABLE IF NOT EXISTS phone_calls (
        id TEXT PRIMARY KEY,
        caller_character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
        receiver_character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
        caller_number TEXT NOT NULL,
        receiver_number TEXT NOT NULL,
        status TEXT NOT NULL,
        started_at TEXT NOT NULL,
        answered_at TEXT,
        ended_at TEXT,
        duration_seconds INTEGER NOT NULL DEFAULT 0
      )`,
      `CREATE INDEX IF NOT EXISTS idx_phone_calls_caller ON phone_calls(caller_character_id, started_at DESC)`,
      `CREATE INDEX IF NOT EXISTS idx_phone_calls_receiver ON phone_calls(receiver_character_id, started_at DESC)`,

      `CREATE TABLE IF NOT EXISTS character_items (
        id TEXT PRIMARY KEY,
        character_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
        item_id TEXT NOT NULL,
        serial_number TEXT NOT NULL,
        metadata_json TEXT NOT NULL,
        created_at TEXT NOT NULL
      )`,
      `CREATE UNIQUE INDEX IF NOT EXISTS idx_character_items_char_item ON character_items(character_id, item_id)`,

      `CREATE TABLE IF NOT EXISTS player_settings (
        player_uuid TEXT PRIMARY KEY REFERENCES players(uuid) ON DELETE CASCADE,
        settings_json TEXT NOT NULL,
        updated_at TEXT NOT NULL
      )`,
    ],
  },
];

export async function runMigrations(db: Database): Promise<void> {
  await db.execRaw(`
    CREATE TABLE IF NOT EXISTS schema_migrations (
      id TEXT PRIMARY KEY,
      applied_at TEXT NOT NULL
    )
  `);

  const appliedRows = await db.query<{ id: string }>('SELECT id FROM schema_migrations');
  const applied = new Set(appliedRows.map((r) => r.id));

  for (const migration of MIGRATIONS) {
    if (applied.has(migration.id)) continue;
    await db.transaction(async (tx) => {
      for (const stmt of migration.upSql) {
        await tx.execRaw(stmt);
      }
      await tx.execute('INSERT INTO schema_migrations (id, applied_at) VALUES (?, ?)', [
        migration.id,
        new Date().toISOString(),
      ]);
    });
    logger.info('Applied database migration', { migration: migration.id });
  }
}
