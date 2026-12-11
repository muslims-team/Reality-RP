import {
  Activity,
  LayoutDashboard,
  LogOut,
  Menu,
  Newspaper,
  Radio,
  Shield,
  Trophy,
  User,
  X,
} from 'lucide-react';
import { useState } from 'react';
import { Link, NavLink } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { useLiveStatus } from '../../context/LiveStatusContext';

const NAV_ITEMS = [
  { to: '/', label: 'Home', end: true },
  { to: '/server', label: 'Server', icon: Activity },
  { to: '/leaderboard', label: 'Leaderboard', icon: Trophy },
  { to: '/news', label: 'News', icon: Newspaper },
];

export function Navbar() {
  const { me, loading, loginWithDiscord, logout } = useAuth();
  const { status } = useLiveStatus();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);

  const handleLogin = async () => {
    setAuthError(null);
    try {
      await loginWithDiscord();
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Discord login unavailable');
    }
  };

  return (
    <header className="sticky top-0 z-40 border-b border-white/[0.08] bg-[#080A0F]/90 backdrop-blur-md">
      <a href="#main-content" className="skip-link">
        Skip to main content
      </a>

      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-4 px-4 sm:px-6">
        <div className="flex items-center gap-6">
          <Link to="/" className="flex items-center gap-2.5 text-white no-underline">
            <span className="flex h-8 w-8 items-center justify-center rounded border border-emerald-500/40 bg-emerald-500/15 font-mono text-sm font-bold text-emerald-300">
              V
            </span>
            <span className="font-display text-base font-bold tracking-tight">
              {status?.serverName || 'Vespera SMP'}
            </span>
          </Link>

          <nav aria-label="Primary" className="hidden md:block">
            <ul className="flex items-center gap-1">
              {NAV_ITEMS.map((item) => (
                <li key={item.to}>
                  <NavLink
                    to={item.to}
                    end={item.end}
                    className={({ isActive }) =>
                      `inline-flex items-center gap-1.5 rounded px-3 py-1.5 text-sm font-medium transition-colors ${
                        isActive
                          ? 'bg-white/[0.08] text-white'
                          : 'text-slate-400 hover:bg-white/[0.04] hover:text-slate-100'
                      }`
                    }
                  >
                    {item.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        </div>

        <div className="flex items-center gap-3">
          <Link
            to="/server"
            className="hidden items-center gap-2 rounded border border-white/10 bg-[#0F131C] px-3 py-1.5 text-xs font-medium text-slate-300 transition-colors hover:border-white/20 sm:inline-flex"
          >
            <Radio
              className={`h-3.5 w-3.5 ${status?.online ? 'text-emerald-400' : 'text-rose-400'}`}
              aria-hidden="true"
            />
            <span>{status?.online ? 'Online' : 'Offline'}</span>
            <span className="font-mono-tabular text-slate-400">
              {status ? `${status.playersOnline}/${status.maxPlayers}` : '—'}
            </span>
          </Link>

          {!loading && me ? (
            <div className="hidden items-center gap-2 md:flex">
              <NavLink
                to="/dashboard"
                className={({ isActive }) =>
                  `inline-flex items-center gap-2 rounded border px-3 py-1.5 text-xs font-medium transition-colors ${
                    isActive
                      ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-200'
                      : 'border-white/10 bg-[#0F131C] text-slate-200 hover:border-white/20'
                  }`
                }
              >
                <LayoutDashboard className="h-3.5 w-3.5" aria-hidden="true" />
                <span>{me.user.discordGlobalName || me.user.discordUsername}</span>
              </NavLink>

              {me.user.role === 'admin' && (
                <NavLink
                  to="/admin"
                  className={({ isActive }) =>
                    `inline-flex items-center gap-1.5 rounded border px-2.5 py-1.5 text-xs font-medium transition-colors ${
                      isActive
                        ? 'border-amber-500/40 bg-amber-500/15 text-amber-200'
                        : 'border-amber-500/20 bg-amber-500/5 text-amber-300 hover:bg-amber-500/15'
                    }`
                  }
                >
                  <Shield className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>Admin</span>
                </NavLink>
              )}

              <button
                type="button"
                onClick={() => void logout()}
                aria-label="Sign out"
                className="inline-flex h-8 w-8 items-center justify-center rounded border border-white/10 bg-[#0F131C] text-slate-400 transition-colors hover:border-rose-500/30 hover:text-rose-300"
              >
                <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>
          ) : (
            <button
              type="button"
              onClick={() => void handleLogin()}
              className="hidden items-center gap-2 rounded border border-emerald-500/40 bg-emerald-500/15 px-3.5 py-1.5 text-xs font-semibold text-emerald-200 transition-colors hover:bg-emerald-500/25 md:inline-flex"
            >
              <User className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Discord Login</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => setMobileOpen((v) => !v)}
            aria-expanded={mobileOpen}
            aria-controls="mobile-nav-drawer"
            aria-label={mobileOpen ? 'Close menu' : 'Open menu'}
            className="inline-flex h-9 w-9 items-center justify-center rounded border border-white/10 bg-[#0F131C] text-slate-200 md:hidden"
          >
            {mobileOpen ? <X className="h-4 w-4" aria-hidden="true" /> : <Menu className="h-4 w-4" aria-hidden="true" />}
          </button>
        </div>
      </div>

      {authError && (
        <div role="alert" className="border-t border-rose-500/20 bg-rose-500/10 px-4 py-2 text-center text-xs text-rose-200">
          {authError}
        </div>
      )}

      {mobileOpen && (
        <nav
          id="mobile-nav-drawer"
          aria-label="Mobile"
          className="border-t border-white/[0.08] bg-[#0B0E15] px-4 py-4 md:hidden"
        >
          <ul className="space-y-1">
            {NAV_ITEMS.map((item) => (
              <li key={item.to}>
                <NavLink
                  to={item.to}
                  end={item.end}
                  onClick={() => setMobileOpen(false)}
                  className={({ isActive }) =>
                    `block rounded px-3 py-2 text-sm font-medium ${
                      isActive ? 'bg-white/10 text-white' : 'text-slate-300 hover:bg-white/5'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              </li>
            ))}
            {me ? (
              <>
                <li>
                  <NavLink
                    to="/dashboard"
                    onClick={() => setMobileOpen(false)}
                    className="block rounded px-3 py-2 text-sm font-medium text-emerald-300 hover:bg-white/5"
                  >
                    Dashboard
                  </NavLink>
                </li>
                {me.user.role === 'admin' && (
                  <li>
                    <NavLink
                      to="/admin"
                      onClick={() => setMobileOpen(false)}
                      className="block rounded px-3 py-2 text-sm font-medium text-amber-300 hover:bg-white/5"
                    >
                      Admin Panel
                    </NavLink>
                  </li>
                )}
                <li>
                  <button
                    type="button"
                    onClick={() => {
                      setMobileOpen(false);
                      void logout();
                    }}
                    className="w-full rounded px-3 py-2 text-left text-sm font-medium text-rose-300 hover:bg-white/5"
                  >
                    Sign Out
                  </button>
                </li>
              </>
            ) : (
              <li className="pt-2">
                <button
                  type="button"
                  onClick={() => {
                    setMobileOpen(false);
                    void handleLogin();
                  }}
                  className="w-full rounded border border-emerald-500/40 bg-emerald-500/15 px-3 py-2 text-sm font-semibold text-emerald-200"
                >
                  Sign in with Discord
                </button>
              </li>
            )}
          </ul>
        </nav>
      )}
    </header>
  );
}
