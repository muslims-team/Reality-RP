import {
  ArrowRight,
  Blocks,
  Cpu,
  ExternalLink,
  Link2,
  MessageSquare,
  Radio,
  ShieldCheck,
  Trophy,
  Users,
} from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { JoinServerModal } from '../components/JoinServerModal';
import { Badge } from '../components/ui/Badge';
import { CopyButton } from '../components/ui/CopyButton';
import { PlayerAvatar } from '../components/ui/PlayerAvatar';
import { useLiveStatus } from '../context/LiveStatusContext';
import { api } from '../lib/api';
import { formatCompactNumber, formatDuration, formatRelativeTime } from '../lib/format';
import type { AnnouncementPost } from '../types/api';

const FEATURES = [
  {
    icon: Cpu,
    title: 'Paper 26.1.2 Performance',
    description:
      'Asynchronous telemetry and non-blocking event syncing tuned for low-overhead survival servers.',
  },
  {
    icon: MessageSquare,
    title: 'Two-Way Discord Chat',
    description:
      'Verified cross-platform bridge relaying in-game and Discord channel chat without loops or spam.',
  },
  {
    icon: Link2,
    title: 'Cryptographic Account Linking',
    description:
      'Bind your Discord identity and Minecraft UUID in seconds using single-use expiring verification codes.',
  },
  {
    icon: Trophy,
    title: 'Real-Time Leaderboards',
    description:
      'Playtime sessions, combat ratios, and block statistics persisted safely and ranked live.',
  },
  {
    icon: ShieldCheck,
    title: 'Privacy & Role Controls',
    description:
      'Control whether your profile and linked Discord tag are publicly visible directly from your dashboard.',
  },
  {
    icon: Blocks,
    title: 'Unified Event Feed',
    description:
      'Server launches, maintenance notices, and community events synchronized across web and Discord.',
  },
];

export function HomePage() {
  const { status, loading } = useLiveStatus();
  const [news, setNews] = useState<AnnouncementPost[]>([]);
  const [joinOpen, setJoinOpen] = useState(false);

  useEffect(() => {
    document.title = 'Home | Vespera SMP';
    void api
      .getNews({ limit: 3 })
      .then((res) => setNews(res.posts))
      .catch(() => setNews([]));
  }, []);

  const serverIp = status?.serverIp || 'play.vespera.gg';
  const version = status?.version || '26.1.2';
  const software = status?.software || 'Paper';
  const discordUrl = status?.discordInviteUrl || 'https://discord.gg/vespera';

  return (
    <div className="bg-architectural-grid">
      {/* Hero */}
      <section className="relative border-b border-white/[0.08] py-16 sm:py-24">
        <div
          className="pointer-events-none absolute inset-x-0 top-0 h-80 bg-gradient-to-b from-emerald-500/[0.07] via-transparent to-transparent"
          aria-hidden="true"
        />
        <div className="relative mx-auto grid max-w-7xl items-center gap-10 px-4 sm:px-6 lg:grid-cols-12">
          <div className="lg:col-span-7">
            <div className="flex flex-wrap items-center gap-2.5">
              <Badge tone={status?.online ? 'emerald' : 'rose'}>
                <Radio className="h-3 w-3" aria-hidden="true" />
                <span>{loading ? 'Checking Status…' : status?.online ? 'Server Online' : 'Server Offline'}</span>
              </Badge>
              <Badge tone="slate">
                <span className="font-mono-tabular">
                  {software} {version}
                </span>
              </Badge>
            </div>

            <h1 className="mt-5 text-4xl font-extrabold tracking-tight text-white sm:text-5xl lg:text-6xl">
              {status?.serverName || 'Vespera SMP'}
            </h1>
            <p className="mt-4 max-w-2xl text-base leading-relaxed text-slate-300 sm:text-lg">
              A unified Minecraft survival network where in-game activity, Discord community channels, and live player
              telemetry operate as one cohesive platform.
            </p>

            {/* IP + CTA Row */}
            <div className="mt-8 flex flex-col gap-3 sm:flex-row sm:items-center">
              <div className="flex items-center justify-between gap-3 rounded-md border border-white/12 bg-[#0F131C] px-4 py-2.5">
                <div>
                  <span className="block text-[10px] font-semibold uppercase tracking-widest text-slate-400">
                    Server Address
                  </span>
                  <span className="font-mono-tabular text-sm font-semibold text-emerald-300">{serverIp}</span>
                </div>
                <CopyButton value={serverIp} label="Copy IP" />
              </div>

              <button
                type="button"
                onClick={() => setJoinOpen(true)}
                className="inline-flex items-center justify-center gap-2 rounded-md border border-emerald-400/40 bg-emerald-500 px-5 py-3 text-sm font-semibold text-slate-950 transition-colors hover:bg-emerald-400"
              >
                <span>Join Server</span>
                <ArrowRight className="h-4 w-4" aria-hidden="true" />
              </button>

              <a
                href={discordUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center justify-center gap-2 rounded-md border border-white/12 bg-[#0F131C] px-5 py-3 text-sm font-semibold text-slate-200 transition-colors hover:border-white/25 hover:text-white"
              >
                <span>Discord</span>
                <ExternalLink className="h-4 w-4 text-slate-400" aria-hidden="true" />
              </a>
            </div>
          </div>

          {/* Telemetry Summary Panel */}
          <div className="lg:col-span-5">
            <div className="surface-card rounded-md border border-white/10 bg-[#0F131C] p-6">
              <div className="flex items-center justify-between border-b border-white/[0.08] pb-4">
                <div>
                  <h2 className="text-sm font-semibold text-white">Live Server Telemetry</h2>
                  <p className="mt-0.5 text-xs text-slate-400">
                    {status?.motd || 'Real-time Paper bridge status'}
                  </p>
                </div>
                <Link to="/server" className="text-xs font-medium text-emerald-300 hover:text-emerald-200">
                  Full status →
                </Link>
              </div>

              <dl className="mt-4 grid grid-cols-2 gap-4">
                <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                  <dt className="text-xs text-slate-400">Players Online</dt>
                  <dd className="font-mono-tabular mt-1 text-xl font-semibold text-white">
                    {status ? `${status.playersOnline} / ${status.maxPlayers}` : '—'}
                  </dd>
                </div>
                <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                  <dt className="text-xs text-slate-400">Tracked Players</dt>
                  <dd className="font-mono-tabular mt-1 text-xl font-semibold text-white">
                    {status ? formatCompactNumber(status.stats.totalPlayers) : '—'}
                  </dd>
                </div>
                <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                  <dt className="text-xs text-slate-400">Total Playtime</dt>
                  <dd className="font-mono-tabular mt-1 text-xl font-semibold text-white">
                    {status ? formatDuration(status.stats.totalPlaytimeSeconds) : '—'}
                  </dd>
                </div>
                <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                  <dt className="text-xs text-slate-400">Uptime</dt>
                  <dd className="font-mono-tabular mt-1 text-xl font-semibold text-white">
                    {status?.online ? formatDuration(status.uptimeSeconds) : 'Offline'}
                  </dd>
                </div>
              </dl>

              {status?.online && status.onlinePlayersList.length > 0 && (
                <div className="mt-4 border-t border-white/[0.08] pt-4">
                  <div className="mb-2 flex items-center justify-between text-xs text-slate-400">
                    <span>Active Roster</span>
                    <span>{status.onlinePlayersList.length} connected</span>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {status.onlinePlayersList.slice(0, 8).map((p) => (
                      <Link
                        key={p.uuid}
                        to={`/players/${encodeURIComponent(p.username)}`}
                        className="inline-flex items-center gap-1.5 rounded border border-white/10 bg-[#080A0F] px-2 py-1 text-xs text-slate-200 hover:border-emerald-500/40"
                      >
                        <PlayerAvatar uuid={p.uuid} username={p.username} size={18} />
                        <span>{p.username}</span>
                      </Link>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      </section>

      {/* Features */}
      <section className="border-b border-white/[0.08] py-16">
        <div className="mx-auto max-w-7xl px-4 sm:px-6">
          <div className="max-w-2xl">
            <h2 className="text-2xl font-bold text-white sm:text-3xl">Built as One Integrated Platform</h2>
            <p className="mt-2 text-sm text-slate-400">
              Every action in Minecraft, Discord, and the web dashboard flows through a single authenticated core.
            </p>
          </div>

          <div className="mt-10 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {FEATURES.map((feat) => {
              const Icon = feat.icon;
              return (
                <div
                  key={feat.title}
                  className="surface-card rounded-md border border-white/[0.08] bg-[#0F131C] p-5 transition-colors hover:border-white/[0.16]"
                >
                  <div className="inline-flex h-9 w-9 items-center justify-center rounded border border-emerald-500/25 bg-emerald-500/10 text-emerald-300">
                    <Icon className="h-4 w-4" aria-hidden="true" />
                  </div>
                  <h3 className="mt-4 text-base font-semibold text-white">{feat.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-slate-400">{feat.description}</p>
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* Discord + Latest News */}
      <section className="py-16">
        <div className="mx-auto grid max-w-7xl gap-8 px-4 sm:px-6 lg:grid-cols-12">
          {/* Discord Community Card */}
          <div className="lg:col-span-5">
            <div className="surface-card flex h-full flex-col justify-between rounded-md border border-white/[0.08] bg-[#0F131C] p-6">
              <div>
                <Badge tone="sky">
                  <Users className="h-3 w-3" aria-hidden="true" />
                  <span>Discord Community</span>
                </Badge>
                <h2 className="mt-4 text-2xl font-bold text-white">Connected to the Server</h2>
                <p className="mt-2 text-sm leading-relaxed text-slate-400">
                  Run <code className="font-mono text-emerald-300">/mcstatus</code>,{' '}
                  <code className="font-mono text-emerald-300">/leaderboard</code>, and{' '}
                  <code className="font-mono text-emerald-300">/link</code> directly inside Discord, and chat with online
                  players in real time.
                </p>
              </div>

              <div className="mt-6 flex flex-wrap gap-3">
                <a
                  href={discordUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-2 rounded border border-sky-400/30 bg-sky-500/15 px-4 py-2.5 text-xs font-semibold text-sky-200 hover:bg-sky-500/25"
                >
                  <span>Join Discord Server</span>
                  <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
                </a>
                <Link
                  to="/dashboard"
                  className="inline-flex items-center gap-2 rounded border border-white/10 bg-white/5 px-4 py-2.5 text-xs font-semibold text-slate-200 hover:bg-white/10"
                >
                  <span>Link Account</span>
                </Link>
              </div>
            </div>
          </div>

          {/* Latest News */}
          <div className="lg:col-span-7">
            <div className="flex items-center justify-between">
              <h2 className="text-2xl font-bold text-white">Latest Announcements</h2>
              <Link to="/news" className="text-xs font-medium text-emerald-300 hover:text-emerald-200">
                View all updates →
              </Link>
            </div>

            {news.length === 0 ? (
              <div className="mt-4 rounded-md border border-white/[0.08] bg-[#0F131C] p-6 text-sm text-slate-400">
                No published announcements yet. Administrators can publish server updates and events from the Admin
                Dashboard.
              </div>
            ) : (
              <div className="mt-4 space-y-3">
                {news.map((post) => (
                  <Link
                    key={post.id}
                    to={`/news/${encodeURIComponent(post.slug)}`}
                    className="surface-card block rounded-md border border-white/[0.08] bg-[#0F131C] p-4 transition-colors hover:border-white/20"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <Badge tone={post.category === 'event' ? 'amber' : 'emerald'}>{post.category}</Badge>
                        {post.isPinned && <Badge tone="slate">Pinned</Badge>}
                      </div>
                      <span className="text-xs text-slate-500">{formatRelativeTime(post.createdAt)}</span>
                    </div>
                    <h3 className="mt-2 text-base font-semibold text-white">{post.title}</h3>
                    <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-slate-400">{post.summary}</p>
                  </Link>
                ))}
              </div>
            )}
          </div>
        </div>
      </section>

      <JoinServerModal
        open={joinOpen}
        onClose={() => setJoinOpen(false)}
        serverIp={serverIp}
        version={version}
        software={software}
        discordInviteUrl={discordUrl}
      />
    </div>
  );
}
