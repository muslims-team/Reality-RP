import type { AppEnv } from '../config/env.js';
import type { BotConfig } from '../types/domain.js';
import type { Database } from './client.js';

export const DEFAULT_BOT_CONFIG: BotConfig = {
  chatChannelId: null,
  logsChannelId: null,
  statusChannelId: null,
  announcementsChannelId: null,
  adminLogChannelId: null,
  linkedRoleId: null,
  discordGuildId: null,
  requiredRoleIds: [],
  roleMatchMode: 'any',
  relayChat: true,
  relayJoinsLeaves: true,
  relayStatusChanges: true,
  requireLinkForDiscordChat: false,
};

export async function seedDatabase(db: Database, env: AppEnv): Promise<void> {
  const now = new Date().toISOString();

  const existingStatus = await db.queryOne<{ id: string }>('SELECT id FROM server_status WHERE id = ?', ['primary']);
  if (!existingStatus) {
    await db.execute(
      `INSERT INTO server_status (
        id, online, players_online, max_players, version, software, motd, tps, uptime_seconds, started_at, last_heartbeat_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      ['primary', 0, 0, 20, env.MC_SERVER_VERSION, env.MC_SERVER_SOFTWARE, `${env.MC_SERVER_NAME} — Survival SMP`, null, 0, null, null, now]
    );
  }

  const existingBotConfig = await db.queryOne<{ key: string }>('SELECT key FROM bot_config WHERE key = ?', ['discord_settings']);
  if (!existingBotConfig) {
    await db.execute(
      'INSERT INTO bot_config (key, value_json, updated_at) VALUES (?, ?, ?)',
      ['discord_settings', JSON.stringify(DEFAULT_BOT_CONFIG), now]
    );
  }
}
