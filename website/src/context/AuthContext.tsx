import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { api, TOKEN_STORAGE_KEY } from '../lib/api';
import type { MeResponse } from '../types/api';

interface AuthContextValue {
  token: string | null;
  me: MeResponse | null;
  loading: boolean;
  loginWithDiscord: () => Promise<void>;
  completeOAuthExchange: (code: string) => Promise<void>;
  refreshMe: () => Promise<void>;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => localStorage.getItem(TOKEN_STORAGE_KEY));
  const [me, setMe] = useState<MeResponse | null>(null);
  const [loading, setLoading] = useState<boolean>(Boolean(localStorage.getItem(TOKEN_STORAGE_KEY)));

  const refreshMe = useCallback(async () => {
    const activeToken = localStorage.getItem(TOKEN_STORAGE_KEY);
    if (!activeToken) {
      setMe(null);
      setLoading(false);
      return;
    }
    try {
      const data = await api.getMe();
      setMe(data);
    } catch {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      setToken(null);
      setMe(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refreshMe();
  }, [refreshMe]);

  const loginWithDiscord = useCallback(async () => {
    const { url } = await api.getDiscordAuthUrl();
    window.location.href = url;
  }, []);

  const completeOAuthExchange = useCallback(async (code: string) => {
    setLoading(true);
    const { token: newToken } = await api.exchangeOAuthCode(code);
    localStorage.setItem(TOKEN_STORAGE_KEY, newToken);
    setToken(newToken);
    const data = await api.getMe();
    setMe(data);
    setLoading(false);
  }, []);

  const logout = useCallback(async () => {
    try {
      if (localStorage.getItem(TOKEN_STORAGE_KEY)) {
        await api.logout();
      }
    } catch {
      // Ignore network errors on logout
    } finally {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      setToken(null);
      setMe(null);
    }
  }, []);

  return (
    <AuthContext.Provider
      value={{
        token,
        me,
        loading,
        loginWithDiscord,
        completeOAuthExchange,
        refreshMe,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
