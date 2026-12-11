import { ArrowLeft, Calendar, Clock, Compass, Pickaxe, ShieldCheck, Skull, Swords, Trophy } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '../components/ui/Badge';
import { CopyButton } from '../components/ui/CopyButton';
import { PlayerAvatar } from '../components/ui/PlayerAvatar';
import { StatCard } from '../components/ui/StatCard';
import { api } from '../lib/api';
import { formatDateTime, formatDuration, formatRelativeTime } from '../lib/format';
import type { PlayerProfile } from '../types/api';

export function PlayerProfilePage() {
  const { identifier } = useParams<{ identifier: string }>();
  const [profile, setProfile] = useState<PlayerProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!identifier) return;
    setLoading(true);
    setError(null);
    api
      .getPlayerProfile(identifier)
      .then((data) => {
        setProfile(data);
        document.title = `${data.username} | Vespera SMP`;
      })
      .catch((err) => {
        setError(err instanceof Error ? err.message : 'Unable to load player profile');
        document.title = 'Player Profile | Vespera SMP';
      })
      .finally(() => setLoading(false));
  }, [identifier]);

  if (loading) {
    return (
      <div className="mx-auto max-w-5xl px-4 py-16 text-center text-sm text-slate-400">
        Loading player profile…
      </div>
    );
  }

  if (error || !profile) {
    return (
      <div className="mx-auto max-w-xl px-4 py-16">
        <div className="rounded-md border border-white/10 bg-[#0F131C] p-6 text-center">
          <h1 className="text-xl font-bold text-white">Profile Unavailable</h1>
          <p className="mt-2 text-sm text-slate-400">{error || 'Player could not be found.'}</p>
          <Link
            to="/leaderboard"
            className="mt-5 inline-flex items-center gap-2 rounded border border-white/12 bg-white/5 px-4 py-2 text-xs font-semibold text-white hover:bg-white/10"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Back to Leaderboard</span>
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
      <Link
        to="/leaderboard"
        className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-400 hover:text-white"
      >
        <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
        <span>Leaderboard</span>
      </Link>

      {/* Profile Header */}
      <div className="mt-4 flex flex-col justify-between gap-6 rounded-md border border-white/10 bg-[#0F131C] p-6 md:flex-row md:items-center">
        <div className="flex items-center gap-5">
          <PlayerAvatar uuid={profile.uuid} username={profile.username} size={72} />
          <div>
            <div className="flex flex-wrap items-center gap-2.5">
              <h1 className="text-2xl font-bold text-white sm:text-3xl">{profile.username}</h1>
              <Badge tone={profile.isOnline ? 'emerald' : 'slate'}>
                {profile.isOnline ? 'Online' : 'Offline'}
              </Badge>
              <Badge tone="amber">
                <Trophy className="h-3 w-3" aria-hidden="true" />
                <span>Rank #{profile.leaderboardPosition}</span>
              </Badge>
            </div>

            <div className="mt-2 flex flex-wrap items-center gap-2">
              <span className="font-mono-tabular text-xs text-slate-400">{profile.uuid}</span>
              <CopyButton value={profile.uuid} label="Copy UUID" />
            </div>

            {profile.linkedAccount.isLinked && (
              <div className="mt-2.5 flex items-center gap-1.5 text-xs text-emerald-300">
                <ShieldCheck className="h-3.5 w-3.5" aria-hidden="true" />
                <span>
                  {profile.linkedAccount.discord
                    ? `Linked to Discord @${profile.linkedAccount.discord.username}`
                    : 'Verified Discord Account Linked'}
                </span>
              </div>
            )}
          </div>
        </div>

        <div className="grid grid-cols-2 gap-4 border-t border-white/[0.08] pt-4 text-xs md:border-l md:border-t-0 md:pl-6 md:pt-0">
          <div>
            <span className="flex items-center gap-1.5 text-slate-400">
              <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
              First Joined
            </span>
            <span className="mt-1 block font-medium text-slate-200">{formatDateTime(profile.firstJoin)}</span>
          </div>
          <div>
            <span className="flex items-center gap-1.5 text-slate-400">
              <Clock className="h-3.5 w-3.5" aria-hidden="true" />
              Last Seen
            </span>
            <span className="mt-1 block font-medium text-slate-200">
              {profile.isOnline ? 'Active now' : formatRelativeTime(profile.lastSeen)}
            </span>
          </div>
        </div>
      </div>

      {/* Stats Grid */}
      <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard
          label="Total Playtime"
          value={formatDuration(profile.totalPlaytimeSeconds)}
          subtext={`${profile.totalJoins.toLocaleString()} sessions`}
          icon={<Clock className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Combat (K / D)"
          value={`${profile.kills} / ${profile.deaths}`}
          subtext={`K/D Ratio: ${profile.kdRatio}`}
          icon={<Swords className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Mob Kills"
          value={profile.mobKills.toLocaleString()}
          subtext={profile.lastWorld ? `Last world: ${profile.lastWorld}` : undefined}
          icon={<Skull className="h-4 w-4" aria-hidden="true" />}
        />
        <StatCard
          label="Blocks Mined / Placed"
          value={`${profile.blocksBroken.toLocaleString()} / ${profile.blocksPlaced.toLocaleString()}`}
          icon={<Pickaxe className="h-4 w-4" aria-hidden="true" />}
        />
      </div>

      {/* Recent Playtime Sessions */}
      <section className="mt-8 rounded-md border border-white/[0.08] bg-[#0F131C] p-5">
        <div className="flex items-center justify-between border-b border-white/[0.08] pb-3">
          <h2 className="text-base font-semibold text-white">Recent Play Sessions</h2>
          {profile.lastWorld && (
            <span className="inline-flex items-center gap-1.5 text-xs text-slate-400">
              <Compass className="h-3.5 w-3.5" aria-hidden="true" />
              <span>{profile.lastWorld}</span>
            </span>
          )}
        </div>

        {profile.recentSessions.length === 0 ? (
          <p className="py-6 text-center text-sm text-slate-400">No recorded playtime sessions yet.</p>
        ) : (
          <ul className="mt-3 divide-y divide-white/[0.06]">
            {profile.recentSessions.map((session) => (
              <li key={session.id} className="flex flex-wrap items-center justify-between gap-2 py-3 text-xs">
                <div>
                  <span className="font-medium text-slate-200">{formatDateTime(session.startedAt)}</span>
                  <span className="ml-2 text-slate-500">({session.endReason})</span>
                </div>
                <span className="font-mono-tabular font-semibold text-emerald-300">
                  {session.endedAt ? formatDuration(session.durationSeconds) : 'Active session'}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
