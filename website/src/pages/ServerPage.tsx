import { Activity, Clock, Cpu, Pickaxe, Radio, RefreshCw, Swords, Users } from 'lucide-react';
import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Badge } from '../components/ui/Badge';
import { CopyButton } from '../components/ui/CopyButton';
import { PlayerAvatar } from '../components/ui/PlayerAvatar';
import { StatCard } from '../components/ui/StatCard';
import { useLiveStatus } from '../context/LiveStatusContext';
import { formatCompactNumber, formatDateTime, formatDuration, formatRelativeTime } from '../lib/format';

export function ServerPage() {
  const { status, activity, wsConnected, loading, error, refreshStatus } = useLiveStatus();

  useEffect(() => {
    document.title = 'Server Telemetry | Vespera SMP';
  }, []);

  return (
    <div className="mx-auto max-w-7xl px-4 py-10 sm:px-6">
      <div className="flex flex-col justify-between gap-4 border-b border-white/[0.08] pb-6 sm:flex-row sm:items-center">
        <div>
          <div className="flex flex-wrap items-center gap-2.5">
            <Badge tone={status?.online ? 'emerald' : 'rose'}>
              <Radio className="h-3 w-3" aria-hidden="true" />
              <span>{loading ? 'Checking…' : status?.online ? 'Online' : 'Offline'}</span>
            </Badge>
            <Badge tone={wsConnected ? 'sky' : 'slate'}>
              <span>{wsConnected ? 'Live Stream' : 'Polling Mode'}</span>
            </Badge>
          </div>
          <h1 className="mt-3 text-3xl font-bold text-white">Server Telemetry &amp; Roster</h1>
          <p className="mt-1 text-sm text-slate-400">
            Real-time status reported by the Paper {status?.version || '26.1.2'} plugin.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="flex items-center gap-2 rounded border border-white/10 bg-[#0F131C] px-3 py-1.5">
            <span className="font-mono-tabular text-xs text-emerald-300">{status?.serverIp || 'play.vespera.gg'}</span>
            <CopyButton value={status?.serverIp || 'play.vespera.gg'} label="Copy" />
          </div>
          <button
            type="button"
            onClick={() => void refreshStatus()}
            className="inline-flex items-center gap-1.5 rounded border border-white/10 bg-[#0F131C] px-3 py-2 text-xs font-medium text-slate-200 hover:border-white/20"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {error && (
        <div role="alert" className="mt-6 rounded border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      {/* Primary KPIs */}
      <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard
          label="Online Players"
          value={status ? `${status.playersOnline} / ${status.maxPlayers}` : '—'}
          subtext={status?.online ? 'Slots currently active' : 'Server is offline'}
          icon={<Users className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Server Software"
          value={status ? `${status.software} ${status.version}` : '—'}
          subtext={`Last heartbeat: ${formatRelativeTime(status?.lastHeartbeatAt)}`}
          icon={<Cpu className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Tick Rate (TPS)"
          value={status?.online && status.tps !== null ? status.tps.toFixed(2) : 'N/A'}
          subtext="Target: 20.00 TPS"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Session Uptime"
          value={status?.online ? formatDuration(status.uptimeSeconds) : 'Offline'}
          subtext={status?.startedAt ? `Started ${formatDateTime(status.startedAt)}` : 'Waiting for server start'}
          icon={<Clock className="h-4 w-4" aria-hidden="true" />}
        />
      </div>

      {/* Aggregate Stats */}
      <div className="mt-4 grid gap-4 sm:grid-cols-3">
        <StatCard
          label="Total Unique Players"
          value={status ? status.stats.totalPlayers.toLocaleString() : '—'}
          icon={<Users className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Combined Playtime"
          value={status ? formatDuration(status.stats.totalPlaytimeSeconds) : '—'}
          icon={<Clock className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Blocks Mined / PvP Kills"
          value={
            status
              ? `${formatCompactNumber(status.stats.totalBlocksBroken)} / ${formatCompactNumber(status.stats.totalKills)}`
              : '—'
          }
          icon={
            <span className="inline-flex gap-1">
              <Pickaxe className="h-4 w-4" aria-hidden="true" />
              <Swords className="h-4 w-4" aria-hidden="true" />
            </span>
          }
        />
      </div>

      <div className="mt-8 grid gap-8 lg:grid-cols-12">
        {/* Online Players List */}
        <section className="lg:col-span-7">
          <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-5">
            <div className="flex items-center justify-between border-b border-white/[0.08] pb-3">
              <h2 className="text-base font-semibold text-white">Online Players</h2>
              <span className="font-mono-tabular text-xs text-slate-400">
                {status?.online ? `${status.onlinePlayersList.length} visible` : 'Offline'}
              </span>
            </div>

            {!status?.online ? (
              <p className="py-8 text-center text-sm text-slate-400">
                The Minecraft server is currently offline or has not sent a recent heartbeat.
              </p>
            ) : status.onlinePlayersList.length === 0 ? (
              <p className="py-8 text-center text-sm text-slate-400">No players are currently online.</p>
            ) : (
              <ul className="mt-4 grid gap-2.5 sm:grid-cols-2">
                {status.onlinePlayersList.map((player) => (
                  <li key={player.uuid}>
                    <Link
                      to={`/players/${encodeURIComponent(player.username)}`}
                      className="flex items-center justify-between rounded border border-white/[0.07] bg-[#080A0F] p-3 transition-colors hover:border-emerald-500/40"
                    >
                      <div className="flex items-center gap-3">
                        <PlayerAvatar uuid={player.uuid} username={player.username} size={36} />
                        <div>
                          <div className="text-sm font-semibold text-white">{player.username}</div>
                          <div className="text-xs text-slate-400">
                            {player.world || 'overworld'}
                            {player.discordTag ? ` • @${player.discordTag}` : ''}
                          </div>
                        </div>
                      </div>
                      <span className="font-mono-tabular text-xs text-emerald-300">
                        {player.sessionStartedAt
                          ? formatDuration(
                              Math.floor((Date.now() - new Date(player.sessionStartedAt).getTime()) / 1000)
                            )
                          : 'Active'}
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </section>

        {/* Live Activity Feed */}
        <section className="lg:col-span-5">
          <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-5">
            <div className="flex items-center justify-between border-b border-white/[0.08] pb-3">
              <h2 className="text-base font-semibold text-white">Recent Server Activity</h2>
              <span className="text-xs text-slate-400">Live events</span>
            </div>

            {activity.length === 0 ? (
              <p className="py-8 text-center text-sm text-slate-400">No recorded server activity yet.</p>
            ) : (
              <ul className="mt-3 divide-y divide-white/[0.06]">
                {activity.slice(0, 12).map((item) => (
                  <li key={item.id} className="flex items-start justify-between gap-3 py-2.5 text-xs">
                    <span className="text-slate-200">{item.message}</span>
                    <span className="shrink-0 text-slate-500">{formatRelativeTime(item.createdAt)}</span>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
