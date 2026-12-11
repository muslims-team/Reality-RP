import { Link } from 'react-router-dom';
import { useLiveStatus } from '../../context/LiveStatusContext';

export function Footer() {
  const { status, wsConnected } = useLiveStatus();

  return (
    <footer className="border-t border-white/[0.08] bg-[#06080C] py-12 text-sm text-slate-400">
      <div className="mx-auto grid max-w-7xl gap-8 px-4 sm:grid-cols-2 sm:px-6 lg:grid-cols-4">
        <div className="space-y-3">
          <div className="flex items-center gap-2 text-white">
            <span className="flex h-6 w-6 items-center justify-center rounded border border-emerald-500/40 bg-emerald-500/15 font-mono text-xs font-bold text-emerald-300">
              V
            </span>
            <span className="font-display font-semibold">{status?.serverName || 'Vespera SMP'}</span>
          </div>
          <p className="text-xs leading-relaxed text-slate-400">
            Unified Minecraft Paper {status?.version || '26.1.2'}, Discord community bot, and real-time player platform.
          </p>
          <p className="font-mono-tabular text-xs text-slate-500">
            IP: {status?.serverIp || 'play.vespera.gg'}
          </p>
        </div>

        <div>
          <h2 className="mb-3 text-xs font-semibold uppercase tracking-wider text-slate-200">Platform</h2>
          <ul className="space-y-2 text-xs">
            <li>
              <Link to="/" className="hover:text-white">
                Home
              </Link>
            </li>
            <li>
              <Link to="/server" className="hover:text-white">
                Live Server Telemetry
              </Link>
            </li>
            <li>
              <Link to="/leaderboard" className="hover:text-white">
                Player Leaderboards
              </Link>
            </li>
            <li>
              <Link to="/news" className="hover:text-white">
                News &amp; Events
              </Link>
            </li>
          </ul>
        </div>

        <div>
          <h2 className="mb-3 text-xs font-semibold uppercase tracking-wider text-slate-200">Account</h2>
          <ul className="space-y-2 text-xs">
            <li>
              <Link to="/dashboard" className="hover:text-white">
                User Dashboard
              </Link>
            </li>
            <li>
              <Link to="/dashboard" className="hover:text-white">
                Link Minecraft Account
              </Link>
            </li>
            <li>
              <a
                href={status?.discordInviteUrl || '#'}
                target="_blank"
                rel="noreferrer"
                className="hover:text-white"
              >
                Discord Community
              </a>
            </li>
          </ul>
        </div>

        <div>
          <h2 className="mb-3 text-xs font-semibold uppercase tracking-wider text-slate-200">System Stream</h2>
          <div className="space-y-2 text-xs">
            <div className="flex items-center gap-2">
              <span
                className={`h-2 w-2 rounded-full ${wsConnected ? 'bg-emerald-400' : 'bg-amber-400'}`}
                aria-hidden="true"
              />
              <span>{wsConnected ? 'Real-time stream active' : 'Polling fallback'}</span>
            </div>
            <p className="text-slate-500">Not affiliated with Mojang AB or Microsoft.</p>
          </div>
        </div>
      </div>
    </footer>
  );
}
