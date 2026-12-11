import type { ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';

export function ProtectedRoute({
  children,
  requireAdmin = false,
}: {
  children: ReactNode;
  requireAdmin?: boolean;
}) {
  const { me, loading, loginWithDiscord } = useAuth();

  if (loading) {
    return (
      <div className="mx-auto max-w-4xl px-4 py-20 text-center text-sm text-slate-400">
        Verifying session...
      </div>
    );
  }

  if (!me) {
    return (
      <div className="mx-auto max-w-md px-4 py-20 text-center">
        <div className="rounded-md border border-white/10 bg-[#0F131C] p-6">
          <h1 className="text-lg font-semibold text-white">Sign in required</h1>
          <p className="mt-2 text-sm text-slate-400">
            Authenticate with your Discord account to access your dashboard and account linking tools.
          </p>
          <button
            type="button"
            onClick={() => void loginWithDiscord()}
            className="mt-5 w-full rounded border border-emerald-500/40 bg-emerald-500/15 px-4 py-2.5 text-sm font-semibold text-emerald-200 hover:bg-emerald-500/25"
          >
            Continue with Discord
          </button>
        </div>
      </div>
    );
  }

  if (requireAdmin && me.user.role !== 'admin') {
    return <Navigate to="/dashboard" replace />;
  }

  return <>{children}</>;
}
