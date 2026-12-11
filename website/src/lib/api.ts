import type {
  AdminLinkEntry,
  AdminLogEntry,
  AdminOverview,
  AnnouncementCategory,
  AnnouncementPost,
  AuthUser,
  BotConfig,
  LeaderboardEntry,
  MeResponse,
  PlayerProfile,
  PublicActivityItem,
  ServerStatus,
} from '../types/api';

const API_BASE = (import.meta.env.VITE_API_URL as string | undefined)?.replace(/\/$/, '') || 'http://localhost:4000';
const WS_OVERRIDE = (import.meta.env.VITE_WS_URL as string | undefined)?.replace(/\/$/, '');

export const TOKEN_STORAGE_KEY = 'vespera_session_token';

export function getBackendBaseUrl(): string {
  return API_BASE;
}

export function getPublicWsUrl(token?: string | null): string {
  const base = WS_OVERRIDE || API_BASE.replace(/^http/i, 'ws');
  const url = `${base}/ws/public`;
  return token ? `${url}?token=${encodeURIComponent(token)}` : url;
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
  }
}

async function request<T>(path: string, init: RequestInit = {}, token?: string | null): Promise<T> {
  const activeToken = token !== undefined ? token : localStorage.getItem(TOKEN_STORAGE_KEY);
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...((init.headers as Record<string, string>) || {}),
  };
  if (activeToken) {
    headers.Authorization = `Bearer ${activeToken}`;
  }

  const res = await fetch(`${API_BASE}${path}`, { ...init, headers });
  const json = (await res.json().catch(() => ({}))) as { error?: { code?: string; message?: string } };

  if (!res.ok) {
    throw new ApiError(res.status, json.error?.code || 'API_ERROR', json.error?.message || `Request failed (${res.status})`);
  }
  return json as T;
}

export const api = {
  getServerStatus: () => request<ServerStatus>('/api/public/status'),
  getLeaderboard: (params: { sortBy?: string; search?: string; limit?: number; offset?: number }) => {
    const q = new URLSearchParams();
    if (params.sortBy) q.set('sortBy', params.sortBy);
    if (params.search) q.set('search', params.search);
    if (params.limit) q.set('limit', String(params.limit));
    if (params.offset !== undefined) q.set('offset', String(params.offset));
    return request<{ metric: string; total: number; players: LeaderboardEntry[] }>(`/api/public/leaderboard?${q.toString()}`);
  },
  getPlayerProfile: (identifier: string) =>
    request<PlayerProfile>(`/api/public/players/${encodeURIComponent(identifier)}`),
  getNews: (params: { category?: string; limit?: number } = {}) => {
    const q = new URLSearchParams();
    if (params.category && params.category !== 'all') q.set('category', params.category);
    if (params.limit) q.set('limit', String(params.limit));
    return request<{ posts: AnnouncementPost[] }>(`/api/public/news?${q.toString()}`);
  },
  getNewsPost: (slug: string) => request<{ post: AnnouncementPost }>(`/api/public/news/${encodeURIComponent(slug)}`),
  getPublicActivity: () => request<{ items: PublicActivityItem[] }>('/api/public/activity'),

  // Auth
  getDiscordAuthUrl: () => request<{ url: string }>('/api/auth/discord?mode=json', {}, null),
  exchangeOAuthCode: (code: string) =>
    request<{ token: string; user: AuthUser }>('/api/auth/exchange', {
      method: 'POST',
      body: JSON.stringify({ code }),
    }, null),
  logout: () => request<{ ok: boolean }>('/api/auth/logout', { method: 'POST' }),

  // User Dashboard
  getMe: () => request<MeResponse>('/api/me'),
  updateSettings: (settings: { showProfilePublic?: boolean; showDiscordOnProfile?: boolean }) =>
    request<{ user: AuthUser }>('/api/me/settings', {
      method: 'PATCH',
      body: JSON.stringify(settings),
    }),
  initiateLink: () => request<{ code: string; expiresAt: string; command: string }>('/api/links/initiate', { method: 'POST' }),
  verifyLinkCode: (code: string) =>
    request<{ linked: boolean; playerUuid: string; playerUsername: string }>('/api/links/verify', {
      method: 'POST',
      body: JSON.stringify({ code }),
    }),
  unlinkMinecraft: () => request<{ ok: boolean }>('/api/links/me', { method: 'DELETE' }),

  // Admin
  getAdminOverview: () => request<AdminOverview>('/api/admin/overview'),
  getAdminNews: () => request<{ posts: AnnouncementPost[] }>('/api/admin/news'),
  createAdminNews: (payload: {
    title: string;
    summary: string;
    content: string;
    category: AnnouncementCategory;
    isPinned?: boolean;
    isPublished?: boolean;
    eventStartAt?: string | null;
    eventEndAt?: string | null;
  }) =>
    request<{ post: AnnouncementPost }>('/api/admin/news', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  updateAdminNews: (id: string, payload: Partial<{
    title: string;
    summary: string;
    content: string;
    category: AnnouncementCategory;
    isPinned: boolean;
    isPublished: boolean;
    eventStartAt: string | null;
    eventEndAt: string | null;
  }>) =>
    request<{ post: AnnouncementPost }>(`/api/admin/news/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      body: JSON.stringify(payload),
    }),
  deleteAdminNews: (id: string) =>
    request<{ ok: boolean }>(`/api/admin/news/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  getAdminLinks: (search?: string) => {
    const q = search ? `?search=${encodeURIComponent(search)}` : '';
    return request<{ links: AdminLinkEntry[] }>(`/api/admin/links${q}`);
  },
  revokeAdminLink: (id: string) =>
    request<{ ok: boolean }>(`/api/admin/links/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  getAdminLogs: (params: { level?: string; source?: string } = {}) => {
    const q = new URLSearchParams();
    if (params.level) q.set('level', params.level);
    if (params.source) q.set('source', params.source);
    return request<{ logs: AdminLogEntry[] }>(`/api/admin/logs?${q.toString()}`);
  },
  updateAdminBotConfig: (patch: Partial<BotConfig>) =>
    request<{ config: BotConfig }>('/api/admin/bot-config', {
      method: 'PATCH',
      body: JSON.stringify(patch),
    }),
};
