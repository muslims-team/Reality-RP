export type UserRole = 'user' | 'moderator' | 'admin';

export interface UserRecord {
  id: string;
  discord_id: string;
  discord_username: string;
  discord_global_name: string | null;
  discord_avatar: string | null;
  role: UserRole;
  token_version: number;
  show_profile_public: number;
  show_discord_on_profile: number;
  created_at: string;
  updated_at: string;
}

export interface PlayerRecord {
  uuid: string;
  username: string;
  first_join: string;
  last_seen: string;
  is_online: number;
  total_playtime_seconds: number;
  total_joins: number;
  kills: number;
  deaths: number;
  blocks_broken: number;
  blocks_placed: number;
  mob_kills: number;
  current_session_start: string | null;
  last_world: string | null;
  active_character_id?: string | null;
  updated_at: string;
}

export type CharacterGender = 'male' | 'female';
export type CharacterStatus = 'active' | 'suspended' | 'archived';

export interface CharacterClothingItem {
  id: string;
  color: string;
}

export interface CharacterClothingConfig {
  tshirt: CharacterClothingItem;
  hoodie: CharacterClothingItem;
  jacket: CharacterClothingItem;
  pants: CharacterClothingItem;
  shorts: CharacterClothingItem;
  shoes: CharacterClothingItem;
  accessories: CharacterClothingItem;
}

export interface CharacterAppearanceConfig {
  modelType: 'classic' | 'slim';
  skinTone: string;
  hairStyle: string;
  hairColor: string;
  eyeColor: string;
}

export interface CharacterRecord {
  id: string;
  player_uuid: string;
  slot_index: number;
  first_name: string;
  last_name: string;
  age: number;
  gender: CharacterGender;
  nationality: string;
  birth_month: number;
  birth_day: number;
  appearance_json: string;
  clothing_json: string;
  status: CharacterStatus;
  wallet_cents: number | string;
  bank_cents: number | string;
  economy_initialized: number;
  economy_updated_at: string | null;
  phone_number?: string | null;
  identity_number?: string | null;
  created_at: string;
  last_played_at: string | null;
  updated_at: string;
}

export interface CharacterRpStateRecord {
  character_id: string;
  inventory_json: string;
  jobs_json: string;
  vehicles_json: string;
  properties_json: string;
  phone_json: string;
  licenses_json: string;
  skills_json: string;
  progression_json: string;
  history_json: string;
  updated_at: string;
}

export interface ServerStatusRecord {
  id: string;
  online: number;
  players_online: number;
  max_players: number;
  version: string;
  software: string;
  motd: string | null;
  tps: number | null;
  uptime_seconds: number;
  started_at: string | null;
  last_heartbeat_at: string | null;
  updated_at: string;
}

export type AnnouncementCategory = 'announcement' | 'update' | 'event' | 'maintenance';

export interface AnnouncementRecord {
  id: string;
  slug: string;
  title: string;
  summary: string;
  content: string;
  category: AnnouncementCategory;
  is_pinned: number;
  is_published: number;
  event_start_at: string | null;
  event_end_at: string | null;
  author_id: string | null;
  author_name: string;
  created_at: string;
  updated_at: string;
}

export interface ActivityLogRecord {
  id: string;
  source: 'backend' | 'plugin' | 'discord' | 'website' | 'auth' | 'admin';
  level: 'info' | 'warn' | 'error';
  event_type: string;
  message: string;
  metadata_json: string | null;
  actor_id: string | null;
  created_at: string;
}

export interface BotConfig {
  chatChannelId: string | null;
  logsChannelId: string | null;
  statusChannelId: string | null;
  announcementsChannelId: string | null;
  adminLogChannelId: string | null;
  linkedRoleId: string | null;
  discordGuildId: string | null;
  requiredRoleIds: string[];
  roleMatchMode: 'any' | 'all';
  relayChat: boolean;
  relayJoinsLeaves: boolean;
  relayStatusChanges: boolean;
  requireLinkForDiscordChat: boolean;
}
