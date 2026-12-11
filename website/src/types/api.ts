export type UserRole = 'user' | 'moderator' | 'admin';

export interface AuthUser {
  id: string;
  discordId: string;
  discordUsername: string;
  discordGlobalName: string | null;
  discordAvatar: string | null;
  avatarUrl: string | null;
  role: UserRole;
  settings: {
    showProfilePublic: boolean;
    showDiscordOnProfile: boolean;
  };
  createdAt: string;
}

export interface OnlinePlayerSummary {
  uuid: string;
  username: string;
  world: string | null;
  sessionStartedAt: string | null;
  discordTag: string | null;
}

export interface ServerStatus {
  serverName: string;
  serverIp: string;
  discordInviteUrl: string;
  online: boolean;
  playersOnline: number;
  maxPlayers: number;
  version: string;
  software: string;
  motd: string;
  tps: number | null;
  uptimeSeconds: number;
  startedAt: string | null;
  lastHeartbeatAt: string | null;
  updatedAt: string;
  onlinePlayersList: OnlinePlayerSummary[];
  stats: {
    totalPlayers: number;
    totalPlaytimeSeconds: number;
    totalKills: number;
    totalBlocksBroken: number;
    totalBlocksPlaced: number;
  };
}

export interface PlayerSummary {
  uuid: string;
  username: string;
  firstJoin: string;
  lastSeen: string;
  isOnline: boolean;
  totalPlaytimeSeconds: number;
  storedPlaytimeSeconds: number;
  totalJoins: number;
  kills: number;
  deaths: number;
  kdRatio: number;
  blocksBroken: number;
  blocksPlaced: number;
  mobKills: number;
  lastWorld: string | null;
  currentSessionStart: string | null;
}

export interface LeaderboardEntry extends PlayerSummary {
  rank: number;
  discordLinked: boolean;
  discordTag: string | null;
}

export interface PlayerProfile extends PlayerSummary {
  leaderboardPosition: number;
  linkedAccount: {
    isLinked: boolean;
    verifiedAt: string | null;
    discord: {
      id: string;
      username: string;
      globalName: string | null;
      avatar: string | null;
    } | null;
  };
  recentSessions: Array<{
    id: string;
    startedAt: string;
    endedAt: string | null;
    durationSeconds: number;
    endReason: string;
  }>;
}

export type AnnouncementCategory = 'announcement' | 'update' | 'event' | 'maintenance';

export interface AnnouncementPost {
  id: string;
  slug: string;
  title: string;
  summary: string;
  content: string;
  category: AnnouncementCategory;
  isPinned: boolean;
  isPublished: boolean;
  eventStartAt: string | null;
  eventEndAt: string | null;
  authorName: string;
  createdAt: string;
  updatedAt: string;
}

export interface PublicActivityItem {
  id: string;
  source: string;
  eventType: string;
  message: string;
  createdAt: string;
}

export interface MeResponse {
  user: AuthUser;
  linkedMinecraft: {
    linkId: string;
    linkedVia: string;
    verifiedAt: string;
    player: PlayerSummary | null;
    leaderboardPosition: number | null;
  } | null;
}

export interface BotConfig {
  chatChannelId: string | null;
  logsChannelId: string | null;
  statusChannelId: string | null;
  announcementsChannelId: string | null;
  adminLogChannelId: string | null;
  linkedRoleId: string | null;
  relayChat: boolean;
  relayJoinsLeaves: boolean;
  relayStatusChanges: boolean;
  requireLinkForDiscordChat: boolean;
}

export interface AdminOverview {
  integrations: {
    database: { healthy: boolean };
    minecraft: {
      serverOnline: boolean;
      wsConnected: boolean;
      lastHeartbeatAt: string | null;
      lastWsSeenAt: string | null;
      version: string;
    };
    discord: {
      wsConnected: boolean;
      lastSeenAt: string | null;
      config: BotConfig;
    };
  };
  counts: {
    users: number;
    players: number;
    links: number;
    announcements: number;
    errors24h: number;
  };
  serverStatus: ServerStatus;
}

export interface AdminLinkEntry {
  id: string;
  linked_via: string;
  verified_at: string;
  user_id: string;
  discord_id: string;
  discord_username: string;
  player_uuid: string;
  player_username: string;
}

export interface AdminLogEntry {
  id: string;
  source: string;
  level: 'info' | 'warn' | 'error';
  eventType: string;
  message: string;
  metadata: Record<string, unknown> | null;
  actorId: string | null;
  createdAt: string;
}
