import EventEmitter from 'node:events';
import WebSocket from 'ws';
import type { BotEnv } from '../config/env.js';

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

export interface ServerStatusPayload {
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
  lastHeartbeatAt: string | null;
  onlinePlayersList: Array<{
    uuid: string;
    username: string;
    world: string | null;
    sessionStartedAt: string | null;
    discordTag: string | null;
  }>;
  stats: {
    totalPlayers: number;
    totalPlaytimeSeconds: number;
    totalKills: number;
    totalBlocksBroken: number;
    totalBlocksPlaced: number;
  };
}

export interface PlayerProfilePayload {
  uuid: string;
  username: string;
  firstJoin: string;
  lastSeen: string;
  isOnline: boolean;
  totalPlaytimeSeconds: number;
  totalJoins: number;
  kills: number;
  deaths: number;
  kdRatio: number;
  blocksBroken: number;
  blocksPlaced: number;
  mobKills: number;
  lastWorld: string | null;
  leaderboardPosition: number;
  linkedAccount: {
    isLinked: boolean;
    verifiedAt: string | null;
    discord: {
      id: string;
      username: string;
      globalName: string | null;
    } | null;
  };
}

export class BackendApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
  }
}

export class BackendClient extends EventEmitter {
  private ws: WebSocket | null = null;
  private reconnectDelayMs = 2000;
  private reconnectTimer: NodeJS.Timeout | null = null;
  private pingTimer: NodeJS.Timeout | null = null;
  private closed = false;
  private cachedConfig: BotConfig | null = null;

  constructor(private readonly env: BotEnv) {
    super();
  }

  private async request<T>(path: string, init: RequestInit = {}): Promise<T> {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 12000);
    try {
      const res = await fetch(`${this.env.backendBase}${path}`, {
        ...init,
        signal: controller.signal,
        headers: {
          'Content-Type': 'application/json',
          'X-Bot-Key': this.env.BOT_API_KEY,
          ...(init.headers || {}),
        },
      });
      const data = (await res.json().catch(() => ({}))) as {
        error?: { code?: string; message?: string };
      };
      if (!res.ok) {
        throw new BackendApiError(
          res.status,
          data.error?.code || 'API_ERROR',
          data.error?.message || `Backend returned HTTP ${res.status}`
        );
      }
      return data as T;
    } finally {
      clearTimeout(timeout);
    }
  }

  async getConfig(force = false): Promise<BotConfig> {
    if (this.cachedConfig && !force) return this.cachedConfig;
    const { config } = await this.request<{ config: BotConfig }>('/api/bot/config');
    this.cachedConfig = config;
    return config;
  }

  async updateConfig(patch: Partial<BotConfig>): Promise<BotConfig> {
    const { config } = await this.request<{ config: BotConfig }>('/api/bot/config', {
      method: 'PATCH',
      body: JSON.stringify(patch),
    });
    this.cachedConfig = config;
    return config;
  }

  async getStatus(): Promise<ServerStatusPayload> {
    return this.request<ServerStatusPayload>('/api/bot/status');
  }

  async getLeaderboard(sortBy = 'playtime', limit = 10) {
    return this.request<{
      metric: string;
      total: number;
      players: Array<{
        rank: number;
        uuid: string;
        username: string;
        isOnline: boolean;
        totalPlaytimeSeconds: number;
        kills: number;
        mobKills: number;
        blocksBroken: number;
        blocksPlaced: number;
      }>;
    }>(`/api/bot/leaderboard?sortBy=${encodeURIComponent(sortBy)}&limit=${limit}`);
  }

  async getPlayer(identifier: string): Promise<PlayerProfilePayload> {
    return this.request<PlayerProfilePayload>(`/api/bot/players/${encodeURIComponent(identifier)}`);
  }

  async getLinkedPlayerByDiscordId(discordId: string) {
    return this.request<{ player: PlayerProfilePayload | null }>(
      `/api/bot/discord-users/${encodeURIComponent(discordId)}/player`
    );
  }

  async initiateLink(profile: {
    discordId: string;
    username: string;
    globalName?: string | null;
    avatar?: string | null;
  }) {
    return this.request<{ code: string; expiresAt: string; command: string }>('/api/bot/link/initiate', {
      method: 'POST',
      body: JSON.stringify(profile),
    });
  }

  async verifyLink(
    profile: {
      discordId: string;
      username: string;
      globalName?: string | null;
      avatar?: string | null;
    },
    code: string
  ) {
    return this.request<{ linked: boolean; playerUuid: string; playerUsername: string }>('/api/bot/link/verify', {
      method: 'POST',
      body: JSON.stringify({ ...profile, code }),
    });
  }

  async unlink(discordId: string) {
    return this.request<{ ok: boolean }>('/api/bot/unlink', {
      method: 'POST',
      body: JSON.stringify({ discordId }),
    });
  }

  async reportUnlinkDmStatus(transactionId: string, delivered: boolean, error?: string) {
    return this.request<{ ok: boolean }>('/api/bot/unlink/dm-status', {
      method: 'POST',
      body: JSON.stringify({ transactionId, delivered, error }),
    }).catch(() => undefined);
  }

  async confirmUnlink(discordId: string, code: string, transactionId?: string) {
    return this.request<{ ok: boolean; playerUuid: string; playerUsername: string }>('/api/bot/unlink/confirm', {
      method: 'POST',
      body: JSON.stringify({ discordId, code, ...(transactionId ? { transactionId } : {}) }),
    });
  }

  async cancelUnlink(discordId: string, transactionId?: string) {
    return this.request<{ ok: boolean }>('/api/bot/unlink/cancel', {
      method: 'POST',
      body: JSON.stringify({ discordId, ...(transactionId ? { transactionId } : {}) }),
    });
  }

  async reportRoleCheckResult(payload: {
    requestId: string;
    discordId: string;
    guildId: string;
    inGuild: boolean;
    roleIds: string[];
    username?: string;
    globalName?: string | null;
    avatar?: string | null;
    error?: string;
  }) {
    return this.request<{ ok: boolean; matched: boolean }>('/api/bot/role-check-result', {
      method: 'POST',
      body: JSON.stringify(payload),
    }).catch(() => undefined);
  }

  async reportMemberState(payload: {
    discordId: string;
    guildId: string;
    inGuild: boolean;
    roleIds: string[];
    username?: string;
    globalName?: string | null;
    avatar?: string | null;
  }) {
    return this.request<{ ok: boolean }>('/api/bot/member-state', {
      method: 'POST',
      body: JSON.stringify(payload),
    }).catch(() => undefined);
  }

  async authLookup(identifier: string) {
    return this.request<{
      found: boolean;
      link: {
        linkId: string;
        linkedVia: string;
        verifiedAt: string;
        linkStatus: string;
        lastVerificationStatus: string;
        lastVerifiedAt: string | null;
        discordInGuild: boolean | null;
        discordId: string;
        discordUsername: string;
        playerUuid: string;
        playerUsername: string;
      } | null;
    }>(`/api/bot/auth-lookup/${encodeURIComponent(identifier)}`);
  }

  async relayDiscordChat(payload: {
    discordId: string;
    discordUsername: string;
    displayName: string;
    message: string;
  }) {
    return this.request<{ ok: boolean; relayed: boolean }>('/api/bot/chat', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  }

  async reportLog(level: 'info' | 'warn' | 'error', eventType: string, message: string) {
    return this.request('/api/bot/log', {
      method: 'POST',
      body: JSON.stringify({ level, eventType, message }),
    }).catch(() => undefined);
  }

  connectWebSocket() {
    if (this.closed) return;
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
      return;
    }

    const ws = new WebSocket(this.env.wsUrl, {
      headers: { 'X-Bot-Key': this.env.BOT_API_KEY },
    });
    this.ws = ws;

    ws.on('open', async () => {
      this.reconnectDelayMs = 2000;
      console.log('[WS] Connected to central backend');
      await this.getConfig(true).catch(() => undefined);
      if (this.pingTimer) clearInterval(this.pingTimer);
      this.pingTimer = setInterval(() => {
        if (ws.readyState === WebSocket.OPEN) {
          ws.send(JSON.stringify({ type: 'ping' }));
        }
      }, 25000);
    });

    ws.on('message', (raw) => {
      try {
        const msg = JSON.parse(raw.toString('utf8')) as { type: string; payload: unknown };
        if (msg.type === 'bot:config_updated') {
          this.cachedConfig = msg.payload as BotConfig;
        }
        this.emit('ws_event', msg);
      } catch {
        // Ignore malformed WS message
      }
    });

    ws.on('close', () => {
      if (this.pingTimer) clearInterval(this.pingTimer);
      if (!this.closed) this.scheduleReconnect();
    });

    ws.on('error', (err) => {
      console.warn('[WS] Connection error:', err.message);
    });
  }

  private scheduleReconnect() {
    if (this.reconnectTimer || this.closed) return;
    const delay = this.reconnectDelayMs;
    this.reconnectDelayMs = Math.min(this.reconnectDelayMs * 2, 30000);
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connectWebSocket();
    }, delay);
  }

  close() {
    this.closed = true;
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer);
    if (this.pingTimer) clearInterval(this.pingTimer);
    this.ws?.close();
  }
}
