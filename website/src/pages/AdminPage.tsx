import {
  Activity,
  Bot,
  Database,
  Link2,
  Newspaper,
  Plus,
  RefreshCw,
  Server,
  ShieldAlert,
  Trash2,
  Unlink,
} from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import { Badge } from '../components/ui/Badge';
import { Modal } from '../components/ui/Modal';
import { StatCard } from '../components/ui/StatCard';
import { api } from '../lib/api';
import { formatDateTime, formatRelativeTime } from '../lib/format';
import type {
  AdminLinkEntry,
  AdminLogEntry,
  AdminOverview,
  AnnouncementCategory,
  AnnouncementPost,
  BotConfig,
} from '../types/api';

type AdminTab = 'overview' | 'news' | 'links' | 'discord' | 'logs';

export function AdminPage() {
  const [tab, setTab] = useState<AdminTab>('overview');
  const [overview, setOverview] = useState<AdminOverview | null>(null);
  const [posts, setPosts] = useState<AnnouncementPost[]>([]);
  const [links, setLinks] = useState<AdminLinkEntry[]>([]);
  const [linkSearch, setLinkSearch] = useState('');
  const [logs, setLogs] = useState<AdminLogEntry[]>([]);
  const [logLevel, setLogLevel] = useState('all');
  const [logSource, setLogSource] = useState('all');
  const [botConfig, setBotConfig] = useState<BotConfig | null>(null);
  const [feedback, setFeedback] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // News Modal Form
  const [newsModalOpen, setNewsModalOpen] = useState(false);
  const [editingPost, setEditingPost] = useState<AnnouncementPost | null>(null);
  const [title, setTitle] = useState('');
  const [summary, setSummary] = useState('');
  const [content, setContent] = useState('');
  const [category, setCategory] = useState<AnnouncementCategory>('announcement');
  const [isPinned, setIsPinned] = useState(false);
  const [isPublished, setIsPublished] = useState(true);
  const [eventStartAt, setEventStartAt] = useState('');
  const [eventEndAt, setEventEndAt] = useState('');

  useEffect(() => {
    document.title = 'Admin Dashboard | Vespera SMP';
  }, []);

  const loadAll = useCallback(async () => {
    try {
      const [ov, newsRes, linksRes, logsRes] = await Promise.all([
        api.getAdminOverview(),
        api.getAdminNews(),
        api.getAdminLinks(linkSearch || undefined),
        api.getAdminLogs({ level: logLevel, source: logSource }),
      ]);
      setOverview(ov);
      setBotConfig(ov.integrations.discord.config);
      setPosts(newsRes.posts);
      setLinks(linksRes.links);
      setLogs(logsRes.logs);
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load admin data' });
    }
  }, [linkSearch, logLevel, logSource]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const openCreateNews = () => {
    setEditingPost(null);
    setTitle('');
    setSummary('');
    setContent('');
    setCategory('announcement');
    setIsPinned(false);
    setIsPublished(true);
    setEventStartAt('');
    setEventEndAt('');
    setNewsModalOpen(true);
  };

  const openEditNews = (post: AnnouncementPost) => {
    setEditingPost(post);
    setTitle(post.title);
    setSummary(post.summary);
    setContent(post.content);
    setCategory(post.category);
    setIsPinned(post.isPinned);
    setIsPublished(post.isPublished);
    setEventStartAt(post.eventStartAt ? post.eventStartAt.slice(0, 16) : '');
    setEventEndAt(post.eventEndAt ? post.eventEndAt.slice(0, 16) : '');
    setNewsModalOpen(true);
  };

  const handleSaveNews = async (e: React.FormEvent) => {
    e.preventDefault();
    setFeedback(null);
    const startIso = category === 'event' && eventStartAt ? new Date(eventStartAt).toISOString() : null;
    const endIso = category === 'event' && eventEndAt ? new Date(eventEndAt).toISOString() : null;
    try {
      if (editingPost) {
        await api.updateAdminNews(editingPost.id, {
          title,
          summary,
          content,
          category,
          isPinned,
          isPublished,
          eventStartAt: startIso,
          eventEndAt: endIso,
        });
        setFeedback({ type: 'ok', text: 'Announcement updated.' });
      } else {
        await api.createAdminNews({
          title,
          summary,
          content,
          category,
          isPinned,
          isPublished,
          eventStartAt: startIso,
          eventEndAt: endIso,
        });
        setFeedback({ type: 'ok', text: 'Announcement created.' });
      }
      setNewsModalOpen(false);
      await loadAll();
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Failed to save announcement' });
    }
  };

  const handleDeleteNews = async (id: string) => {
    setFeedback(null);
    try {
      await api.deleteAdminNews(id);
      setFeedback({ type: 'ok', text: 'Announcement deleted.' });
      await loadAll();
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Delete failed' });
    }
  };

  const handleRevokeLink = async (id: string) => {
    setFeedback(null);
    try {
      await api.revokeAdminLink(id);
      setFeedback({ type: 'ok', text: 'Account link revoked.' });
      await loadAll();
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Revoke failed' });
    }
  };

  const handleSaveBotConfig = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!botConfig) return;
    setFeedback(null);
    try {
      const res = await api.updateAdminBotConfig(botConfig);
      setBotConfig(res.config);
      setFeedback({ type: 'ok', text: 'Discord integration configuration saved.' });
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Failed to save Discord config' });
    }
  };

  const TABS: Array<{ id: AdminTab; label: string }> = [
    { id: 'overview', label: 'Overview & Health' },
    { id: 'news', label: `News & Events (${posts.length})` },
    { id: 'links', label: `Player Links (${links.length})` },
    { id: 'discord', label: 'Discord Integration' },
    { id: 'logs', label: 'Activity & Errors' },
  ];

  return (
    <div className="mx-auto max-w-7xl px-4 py-10 sm:px-6">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/[0.08] pb-6">
        <div>
          <Badge tone="amber">Administrator Control</Badge>
          <h1 className="mt-2 text-3xl font-bold text-white">Ecosystem Operations</h1>
          <p className="mt-1 text-sm text-slate-400">
            Monitor integrations, publish announcements, manage player links, and inspect system logs.
          </p>
        </div>

        <button
          type="button"
          onClick={() => void loadAll()}
          className="inline-flex items-center gap-1.5 rounded border border-white/10 bg-[#0F131C] px-3.5 py-2 text-xs font-medium text-slate-200 hover:border-white/25"
        >
          <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Refresh Data</span>
        </button>
      </div>

      {feedback && (
        <div
          role={feedback.type === 'err' ? 'alert' : 'status'}
          className={`mt-5 rounded border px-4 py-3 text-sm ${
            feedback.type === 'err'
              ? 'border-rose-500/30 bg-rose-500/10 text-rose-200'
              : 'border-emerald-500/30 bg-emerald-500/10 text-emerald-200'
          }`}
        >
          {feedback.text}
        </div>
      )}

      {/* Navigation Tabs */}
      <div className="mt-6 flex flex-wrap gap-2 border-b border-white/[0.08] pb-4" role="tablist" aria-label="Admin sections">
        {TABS.map((t) => (
          <button
            key={t.id}
            role="tab"
            type="button"
            aria-selected={tab === t.id}
            onClick={() => setTab(t.id)}
            className={`rounded border px-3.5 py-2 text-xs font-medium transition-colors ${
              tab === t.id
                ? 'border-emerald-500/40 bg-emerald-500/15 text-emerald-200'
                : 'border-white/10 bg-[#0F131C] text-slate-300 hover:border-white/20'
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {/* TAB: OVERVIEW */}
      {tab === 'overview' && overview && (
        <div className="mt-6 space-y-6">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
            <StatCard label="Registered Users" value={overview.counts.users} />
            <StatCard label="Tracked Players" value={overview.counts.players} />
            <StatCard label="Verified Links" value={overview.counts.links} icon={<Link2 className="h-4 w-4" />} />
            <StatCard label="News Posts" value={overview.counts.announcements} icon={<Newspaper className="h-4 w-4" />} />
            <StatCard
              label="Errors (24h)"
              value={overview.counts.errors24h}
              icon={<ShieldAlert className="h-4 w-4" />}
            />
          </div>

          <div className="grid gap-4 md:grid-cols-3">
            <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-5">
              <div className="flex items-center justify-between">
                <span className="flex items-center gap-2 text-sm font-semibold text-white">
                  <Database className="h-4 w-4 text-emerald-400" aria-hidden="true" />
                  Database
                </span>
                <Badge tone={overview.integrations.database.healthy ? 'emerald' : 'rose'}>
                  {overview.integrations.database.healthy ? 'Healthy' : 'Degraded'}
                </Badge>
              </div>
              <p className="mt-2 text-xs text-slate-400">Persistent relational storage active and responsive.</p>
            </div>

            <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-5">
              <div className="flex items-center justify-between">
                <span className="flex items-center gap-2 text-sm font-semibold text-white">
                  <Server className="h-4 w-4 text-emerald-400" aria-hidden="true" />
                  Minecraft Plugin
                </span>
                <Badge tone={overview.integrations.minecraft.serverOnline ? 'emerald' : 'rose'}>
                  {overview.integrations.minecraft.serverOnline ? 'Online' : 'Offline'}
                </Badge>
              </div>
              <p className="mt-2 text-xs text-slate-400">
                WebSocket: {overview.integrations.minecraft.wsConnected ? 'Connected' : 'Disconnected'} • Last heartbeat:{' '}
                {formatRelativeTime(overview.integrations.minecraft.lastHeartbeatAt)}
              </p>
            </div>

            <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-5">
              <div className="flex items-center justify-between">
                <span className="flex items-center gap-2 text-sm font-semibold text-white">
                  <Bot className="h-4 w-4 text-sky-400" aria-hidden="true" />
                  Discord Bot
                </span>
                <Badge tone={overview.integrations.discord.wsConnected ? 'emerald' : 'amber'}>
                  {overview.integrations.discord.wsConnected ? 'Connected' : 'Disconnected'}
                </Badge>
              </div>
              <p className="mt-2 text-xs text-slate-400">
                Last seen: {formatRelativeTime(overview.integrations.discord.lastSeenAt)}
              </p>
            </div>
          </div>
        </div>
      )}

      {/* TAB: NEWS & EVENTS */}
      {tab === 'news' && (
        <div className="mt-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-semibold text-white">Manage Announcements &amp; Events</h2>
            <button
              type="button"
              onClick={openCreateNews}
              className="inline-flex items-center gap-1.5 rounded border border-emerald-500/40 bg-emerald-500/15 px-3.5 py-2 text-xs font-semibold text-emerald-200 hover:bg-emerald-500/25"
            >
              <Plus className="h-3.5 w-3.5" aria-hidden="true" />
              <span>New Post</span>
            </button>
          </div>

          <div className="divide-y divide-white/[0.06] rounded-md border border-white/[0.08] bg-[#0F131C]">
            {posts.length === 0 ? (
              <p className="p-8 text-center text-sm text-slate-400">No announcements created yet.</p>
            ) : (
              posts.map((post) => (
                <div key={post.id} className="flex flex-wrap items-center justify-between gap-4 p-4">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <Badge tone={post.category === 'event' ? 'amber' : 'emerald'}>{post.category}</Badge>
                      {!post.isPublished && <Badge tone="rose">Draft</Badge>}
                      {post.isPinned && <Badge tone="slate">Pinned</Badge>}
                      <span className="text-sm font-semibold text-white">{post.title}</span>
                    </div>
                    <p className="mt-1 text-xs text-slate-400">{post.summary}</p>
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={() => openEditNews(post)}
                      className="rounded border border-white/12 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-white/10"
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      onClick={() => void handleDeleteNews(post.id)}
                      aria-label={`Delete ${post.title}`}
                      className="inline-flex items-center justify-center rounded border border-rose-500/30 bg-rose-500/10 p-1.5 text-rose-300 hover:bg-rose-500/20"
                    >
                      <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {/* TAB: PLAYER LINKS */}
      {tab === 'links' && (
        <div className="mt-6 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-lg font-semibold text-white">Discord ↔ Minecraft Account Links</h2>
            <input
              type="search"
              value={linkSearch}
              onChange={(e) => setLinkSearch(e.target.value)}
              placeholder="Filter by username…"
              aria-label="Filter account links"
              className="w-64 rounded border border-white/12 bg-[#0F131C] px-3 py-1.5 text-xs text-white placeholder:text-slate-500"
            />
          </div>

          <div className="overflow-x-auto rounded-md border border-white/[0.08] bg-[#0F131C]">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-white/[0.08] bg-[#0B0E15] uppercase tracking-wider text-slate-400">
                <tr>
                  <th scope="col" className="px-4 py-3">Minecraft</th>
                  <th scope="col" className="px-4 py-3">Discord</th>
                  <th scope="col" className="px-4 py-3">Method</th>
                  <th scope="col" className="px-4 py-3">Verified</th>
                  <th scope="col" className="px-4 py-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.06]">
                {links.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="px-4 py-8 text-center text-slate-400">
                      No linked accounts found.
                    </td>
                  </tr>
                ) : (
                  links.map((l) => (
                    <tr key={l.id}>
                      <td className="px-4 py-3 font-medium text-white">{l.player_username}</td>
                      <td className="px-4 py-3 text-slate-300">@{l.discord_username}</td>
                      <td className="px-4 py-3 text-slate-400">{l.linked_via}</td>
                      <td className="px-4 py-3 text-slate-400">{formatDateTime(l.verified_at)}</td>
                      <td className="px-4 py-3 text-right">
                        <button
                          type="button"
                          onClick={() => void handleRevokeLink(l.id)}
                          className="inline-flex items-center gap-1 rounded border border-rose-500/30 bg-rose-500/10 px-2.5 py-1 text-rose-200 hover:bg-rose-500/20"
                        >
                          <Unlink className="h-3 w-3" aria-hidden="true" />
                          <span>Revoke</span>
                        </button>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB: DISCORD CONFIG */}
      {tab === 'discord' && botConfig && (
        <form onSubmit={(e) => void handleSaveBotConfig(e)} className="mt-6 rounded-md border border-white/[0.08] bg-[#0F131C] p-6">
          <h2 className="text-lg font-semibold text-white">Discord Channel &amp; Relay Settings</h2>
          <p className="mt-1 text-xs text-slate-400">
            Enter Discord channel/role snowflake IDs (or configure via <code className="font-mono">/setup</code> in Discord).
          </p>

          <div className="mt-5 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {(
              [
                ['chatChannelId', 'MC ↔ Discord Chat Channel ID'],
                ['logsChannelId', 'Join / Leave Logs Channel ID'],
                ['statusChannelId', 'Server Status Channel ID'],
                ['announcementsChannelId', 'Announcements Channel ID'],
                ['adminLogChannelId', 'Admin Error Logs Channel ID'],
                ['linkedRoleId', 'Linked Member Role ID'],
              ] as const
            ).map(([field, label]) => (
              <div key={field}>
                <label className="block text-xs font-medium text-slate-300">{label}</label>
                <input
                  type="text"
                  value={botConfig[field] || ''}
                  onChange={(e) =>
                    setBotConfig({ ...botConfig, [field]: e.target.value.trim() ? e.target.value.trim() : null })
                  }
                  placeholder="Optional Discord Snowflake ID"
                  className="font-mono-tabular mt-1.5 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-xs text-white placeholder:text-slate-600"
                />
              </div>
            ))}
          </div>

          <div className="mt-6 grid gap-3 border-t border-white/[0.08] pt-5 sm:grid-cols-2">
            {(
              [
                ['relayChat', 'Relay Two-Way Chat Bridge'],
                ['relayJoinsLeaves', 'Post Player Join / Leave Notifications'],
                ['relayStatusChanges', 'Post Server Start / Stop Alerts'],
                ['requireLinkForDiscordChat', 'Require Linked Account to Chat from Discord'],
              ] as const
            ).map(([field, label]) => (
              <label key={field} className="flex cursor-pointer items-center gap-2.5 text-xs text-slate-200">
                <input
                  type="checkbox"
                  checked={botConfig[field]}
                  onChange={(e) => setBotConfig({ ...botConfig, [field]: e.target.checked })}
                  className="h-4 w-4 rounded"
                />
                <span>{label}</span>
              </label>
            ))}
          </div>

          <div className="mt-6 flex justify-end">
            <button
              type="submit"
              className="rounded border border-emerald-500/40 bg-emerald-500/15 px-4 py-2 text-xs font-semibold text-emerald-200 hover:bg-emerald-500/25"
            >
              Save Bot Configuration
            </button>
          </div>
        </form>
      )}

      {/* TAB: ACTIVITY & ERROR LOGS */}
      {tab === 'logs' && (
        <div className="mt-6 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="flex items-center gap-2 text-lg font-semibold text-white">
              <Activity className="h-4 w-4 text-emerald-400" aria-hidden="true" />
              <span>System Activity &amp; Errors</span>
            </h2>
            <div className="flex flex-wrap gap-2">
              <select
                aria-label="Filter log level"
                value={logLevel}
                onChange={(e) => setLogLevel(e.target.value)}
                className="rounded border border-white/12 bg-[#0F131C] px-3 py-1.5 text-xs text-white"
              >
                <option value="all">All Levels</option>
                <option value="info">Info</option>
                <option value="warn">Warnings</option>
                <option value="error">Errors</option>
              </select>
              <select
                aria-label="Filter log source"
                value={logSource}
                onChange={(e) => setLogSource(e.target.value)}
                className="rounded border border-white/12 bg-[#0F131C] px-3 py-1.5 text-xs text-white"
              >
                <option value="all">All Sources</option>
                <option value="plugin">Minecraft Plugin</option>
                <option value="discord">Discord Bot</option>
                <option value="auth">Authentication</option>
                <option value="admin">Admin</option>
                <option value="backend">Backend</option>
              </select>
            </div>
          </div>

          <div className="divide-y divide-white/[0.06] rounded-md border border-white/[0.08] bg-[#0F131C]">
            {logs.length === 0 ? (
              <p className="p-8 text-center text-sm text-slate-400">No log entries match these filters.</p>
            ) : (
              logs.map((log) => (
                <div key={log.id} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 text-xs">
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge tone={log.level === 'error' ? 'rose' : log.level === 'warn' ? 'amber' : 'slate'}>
                      {log.level}
                    </Badge>
                    <Badge tone="sky">{log.source}</Badge>
                    <span className="font-mono text-slate-400">{log.eventType}</span>
                    <span className="text-slate-200">{log.message}</span>
                  </div>
                  <span className="text-slate-500">{formatDateTime(log.createdAt)}</span>
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {/* NEWS CREATE/EDIT MODAL */}
      <Modal
        open={newsModalOpen}
        onClose={() => setNewsModalOpen(false)}
        title={editingPost ? 'Edit Announcement' : 'Create Announcement'}
      >
        <form onSubmit={(e) => void handleSaveNews(e)} className="space-y-4 text-xs">
          <div>
            <label className="block font-medium text-slate-300">Title</label>
            <input
              required
              minLength={3}
              maxLength={160}
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="mt-1 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-sm text-white"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-medium text-slate-300">Category</label>
              <select
                value={category}
                onChange={(e) => setCategory(e.target.value as AnnouncementCategory)}
                className="mt-1 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-sm text-white"
              >
                <option value="announcement">Announcement</option>
                <option value="update">Update</option>
                <option value="event">Event</option>
                <option value="maintenance">Maintenance</option>
              </select>
            </div>
            <div className="flex flex-col justify-end gap-2 pb-1">
              <label className="flex items-center gap-2 text-slate-200">
                <input type="checkbox" checked={isPinned} onChange={(e) => setIsPinned(e.target.checked)} />
                <span>Pin to top</span>
              </label>
              <label className="flex items-center gap-2 text-slate-200">
                <input type="checkbox" checked={isPublished} onChange={(e) => setIsPublished(e.target.checked)} />
                <span>Publish immediately</span>
              </label>
            </div>
          </div>

          {category === 'event' && (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label className="block font-medium text-slate-300">Event Start</label>
                <input
                  type="datetime-local"
                  value={eventStartAt}
                  onChange={(e) => setEventStartAt(e.target.value)}
                  className="mt-1 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-xs text-white"
                />
              </div>
              <div>
                <label className="block font-medium text-slate-300">Event End</label>
                <input
                  type="datetime-local"
                  value={eventEndAt}
                  onChange={(e) => setEventEndAt(e.target.value)}
                  className="mt-1 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-xs text-white"
                />
              </div>
            </div>
          )}

          <div>
            <label className="block font-medium text-slate-300">Summary</label>
            <input
              required
              minLength={5}
              maxLength={400}
              value={summary}
              onChange={(e) => setSummary(e.target.value)}
              className="mt-1 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-sm text-white"
            />
          </div>

          <div>
            <label className="block font-medium text-slate-300">Full Content</label>
            <textarea
              required
              rows={6}
              minLength={10}
              value={content}
              onChange={(e) => setContent(e.target.value)}
              className="mt-1 w-full rounded border border-white/12 bg-[#080A0F] px-3 py-2 text-sm text-white"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setNewsModalOpen(false)}
              className="rounded border border-white/12 bg-white/5 px-4 py-2 font-semibold text-slate-200 hover:bg-white/10"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="rounded border border-emerald-500/40 bg-emerald-500/20 px-4 py-2 font-semibold text-emerald-200 hover:bg-emerald-500/30"
            >
              {editingPost ? 'Save Changes' : 'Create Post'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
