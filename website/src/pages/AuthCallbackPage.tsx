import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';

export function AuthCallbackPage() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { completeOAuthExchange } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const exchangedRef = useRef(false);

  useEffect(() => {
    document.title = 'Authenticating | Vespera SMP';
    if (exchangedRef.current) return;

    const errParam = searchParams.get('error');
    if (errParam) {
      setError(`Discord authentication failed: ${errParam}`);
      return;
    }

    const code = searchParams.get('code');
    if (!code) {
      setError('Missing OAuth2 exchange code.');
      return;
    }

    exchangedRef.current = true;
    completeOAuthExchange(code)
      .then(() => {
        navigate('/dashboard', { replace: true });
      })
      .catch((err) => {
        setError(err instanceof Error ? err.message : 'Unable to complete sign-in');
      });
  }, [searchParams, completeOAuthExchange, navigate]);

  if (error) {
    return (
      <div className="mx-auto max-w-md px-4 py-20 text-center">
        <div className="rounded-md border border-rose-500/30 bg-[#0F131C] p-6">
          <h1 className="text-lg font-semibold text-white">Authentication Error</h1>
          <p className="mt-2 text-sm text-rose-300">{error}</p>
          <Link
            to="/"
            className="mt-5 inline-block rounded border border-white/12 bg-white/5 px-4 py-2 text-xs font-semibold text-white hover:bg-white/10"
          >
            Return Home
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-md px-4 py-20 text-center text-sm text-slate-300">
      Completing Discord sign-in…
    </div>
  );
}
