import { Search, Trophy } from 'lucide-react';
import { useEffect, useId, useState } from 'react';
import { Link } from 'react-router-dom';
import { Badge } from '../components/ui/Badge';
import { PlayerAvatar } from '../components/ui/PlayerAvatar';
import { api } from '../lib/api';
import { formatDuration, formatRelativeTime } from '../lib/format';
import type { LeaderboardEntry } from '../types/api';

const METRICS = [
  { id: 'playtime', label: 'Playtime' },
  { id: 'kills', label: 'Player Kills' },
  { id: 'mob_kills', label: 'Mob Kills' },
  { id: 'blocks_broken', label: 'Blocks Mined' },
  { id: 'blocks_placed', label: 'Blocks Placed' },
  { id: 'joins', label: 'Total Joins' },
] as const;

export function LeaderboardPage() {
  const [sortBy, setSortBy] = useState<string>('playtime');
  const [search, setSearch] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [players, setPlayers] = useState<LeaderboardEntry[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const captionId = useId();
  const searchId = useId();

  useEffect(() => {
    document.title = 'Leaderboard | Vespera SMP';
  }, []);

  useEffect(() => {
    const t = setTimeout(() => setDebouncedSearch(search.trim()), 250);
    return () => clearTimeout(t);
  }, [search]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    api
      .getLeaderboard({ sortBy, search: debouncedSearch, limit: 50 })
      .then((res) => {
        if (!cancelled) {
          setPlayers(res.players);
          setTotal(res.total);
        }
      })
      .catch(() => {
        if (!cancelled) setPlayers([]);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [sortBy, debouncedSearch]);

  const metricLabel = METRICS.find((m) => m.id === sortBy)?.label || 'Playtime';

  const formatMetricValue = (p: LeaderboardEntry) => {
    if (sortBy === 'playtime') return formatDuration(p.totalPlaytimeSeconds);
    if (sortBy === 'kills') return p.kills.toLocaleString();
    if (sortBy === 'mob_kills') return p.mobKills.toLocaleString();
    if (sortBy === 'blocks_broken') return p.blocksBroken.toLocaleString();
    if (sortBy === 'blocks_placed') return p.blocksPlaced.toLocaleString();
    return p.totalJoins.toLocaleString();
  };

  return (
    <div className="mx-auto max-w-7xl px-4 py-10 sm:px-6">
      <div className="flex flex-col justify-between gap-4 border-b border-white/[0.08] pb-6 md:flex-row md:items-end">
        <div>
          <Badge tone="amber">
            <Trophy className="h-3 w-3" aria-hidden="true" />
            <span>Rankings</span>
          </Badge>
          <h1 className="mt-3 text-3xl font-bold text-white">Player Leaderboard</h1>
          <p className="mt-1 text-sm text-slate-400">
            Showing {players.length} of {total} tracked players.
          </p>
        </div>

        <div className="w-full md:w-72">
          <label htmlFor={searchId} className="sr-only">
            Search player username
          </label>
          <div className="relative">
            <Search
              className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
              aria-hidden="true"
            />
            <input
              id={searchId}
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search Minecraft username…"
              className="w-full rounded border border-white/12 bg-[#0F131C] py-2 pl-9 pr-3 text-sm text-white placeholder:text-slate-500"
            />
          </div>
        </div>
      </div>

      {/* Metric Tabs */}
      <div className="mt-6 flex flex-wrap gap-2" role="group" aria-label="Leaderboard sorting metric">
        {METRICS.map((m) => {
          const active = sortBy === m.id;
          return (
            <button
              key={m.id}
              type="button"
              aria-pressed={active}
              onClick={() => setSortBy(m.id)}
              className={`rounded border px-3.5 py-1.5 text-xs font-medium transition-colors ${
                active
                  ? 'border-emerald-500/40 bg-emerald-500/15 text-emerald-200'
                  : 'border-white/10 bg-[#0F131C] text-slate-300 hover:border-white/20 hover:text-white'
              }`}
            >
              {m.label}
            </button>
          );
        })}
      </div>

      {/* Top 3 Podium when unfiltered */}
      {!debouncedSearch && players.length >= 3 && (
        <div className="mt-6 grid gap-4 sm:grid-cols-3">
          {players.slice(0, 3).map((p) => (
            <Link
              key={p.uuid}
              to={`/players/${encodeURIComponent(p.username)}`}
              className="surface-card flex items-center justify-between rounded-md border border-white/10 bg-[#0F131C] p-4 transition-colors hover:border-emerald-500/40"
            >
              <div className="flex items-center gap-3">
                <span
                  className={`font-mono-tabular flex h-8 w-8 items-center justify-center rounded border text-xs font-bold ${
                    p.rank === 1
                      ? 'border-amber-400/50 bg-amber-400/15 text-amber-300'
                      : p.rank === 2
                        ? 'border-slate-300/40 bg-slate-300/10 text-slate-200'
                        : 'border-orange-400/40 bg-orange-400/10 text-orange-300'
                  }`}
                >
                  #{p.rank}
                </span>
                <PlayerAvatar uuid={p.uuid} username={p.username} size={40} />
                <div>
                  <div className="text-sm font-semibold text-white">{p.username}</div>
                  <div className="text-xs text-slate-400">{p.isOnline ? 'Online now' : formatRelativeTime(p.lastSeen)}</div>
                </div>
              </div>
              <div className="font-mono-tabular text-sm font-semibold text-emerald-300">{formatMetricValue(p)}</div>
            </Link>
          ))}
        </div>
      )}

      {/* Semantic Accessible Data Table */}
      <div
        tabIndex={0}
        role="region"
        aria-labelledby={captionId}
        className="table-scroll-region mt-6 rounded-md border border-white/[0.08] bg-[#0F131C]"
      >
        <table className="w-full border-collapse text-left text-sm">
          <caption id={captionId} className="sr-only">
            Minecraft player rankings sorted by {metricLabel}
          </caption>
          <thead className="border-b border-white/[0.08] bg-[#0B0E15] text-xs uppercase tracking-wider text-slate-400">
            <tr>
              <th scope="col" className="px-4 py-3 font-medium">
                Rank
              </th>
              <th scope="col" className="px-4 py-3 font-medium">
                Player
              </th>
              <th scope="col" className="px-4 py-3 font-medium">
                {metricLabel}
              </th>
              <th scope="col" className="hidden px-4 py-3 font-medium sm:table-cell">
                K / D
              </th>
              <th scope="col" className="hidden px-4 py-3 font-medium md:table-cell">
                Blocks Mined
              </th>
              <th scope="col" className="px-4 py-3 font-medium">
                Status
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-white/[0.06]">
            {loading ? (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-slate-400">
                  Loading leaderboard…
                </td>
              </tr>
            ) : players.length === 0 ? (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-slate-400">
                  No matching players found.
                </td>
              </tr>
            ) : (
              players.map((p) => (
                <tr key={p.uuid} className="transition-colors hover:bg-white/[0.02]">
                  <td className="font-mono-tabular px-4 py-3 text-xs font-semibold text-slate-300">#{p.rank}</td>
                  <th scope="row" className="px-4 py-3 font-normal">
                    <Link
                      to={`/players/${encodeURIComponent(p.username)}`}
                      className="inline-flex items-center gap-3 text-white hover:text-emerald-300"
                    >
                      <PlayerAvatar uuid={p.uuid} username={p.username} size={32} />
                      <div>
                        <div className="font-medium">{p.username}</div>
                        {p.discordTag && <div className="text-xs text-slate-400">@{p.discordTag}</div>}
                      </div>
                    </Link>
                  </th>
                  <td className="font-mono-tabular px-4 py-3 font-semibold text-emerald-300">
                    {formatMetricValue(p)}
                  </td>
                  <td className="font-mono-tabular hidden px-4 py-3 text-xs text-slate-300 sm:table-cell">
                    {p.kills} / {p.deaths}
                  </td>
                  <td className="font-mono-tabular hidden px-4 py-3 text-xs text-slate-300 md:table-cell">
                    {p.blocksBroken.toLocaleString()}
                  </td>
                  <td className="px-4 py-3">
                    <Badge tone={p.isOnline ? 'emerald' : 'slate'}>
                      {p.isOnline ? 'Online' : formatRelativeTime(p.lastSeen)}
                    </Badge>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
