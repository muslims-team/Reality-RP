import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { api, getPublicWsUrl } from '../lib/api';
import type { PublicActivityItem, ServerStatus } from '../types/api';
import { useAuth } from './AuthContext';

interface LiveStatusContextValue {
  status: ServerStatus | null;
  activity: PublicActivityItem[];
  wsConnected: boolean;
  loading: boolean;
  error: string | null;
  refreshStatus: () => Promise<void>;
}

const LiveStatusContext = createContext<LiveStatusContextValue | null>(null);

export function LiveStatusProvider({ children }: { children: ReactNode }) {
  const { token, refreshMe } = useAuth();
  const [status, setStatus] = useState<ServerStatus | null>(null);
  const [activity, setActivity] = useState<PublicActivityItem[]>([]);
  const [wsConnected, setWsConnected] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const reconnectDelay = useRef(2000);

  const refreshStatus = useCallback(async () => {
    try {
      const [statusData, activityData] = await Promise.all([api.getServerStatus(), api.getPublicActivity()]);
      setStatus(statusData);
      setActivity(activityData.items);
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to reach server API');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refreshStatus();
  }, [refreshStatus]);

  useEffect(() => {
    let closed = false;
    let ws: WebSocket | null = null;
    let timer: ReturnType<typeof setTimeout> | null = null;

    const connect = () => {
      if (closed) return;
      try {
        ws = new WebSocket(getPublicWsUrl(token));
      } catch {
        return;
      }

      ws.onopen = () => {
        setWsConnected(true);
        reconnectDelay.current = 2000;
      };

      ws.onmessage = (event) => {
        try {
          const msg = JSON.parse(event.data as string) as { type: string; payload: unknown };
          if (msg.type === 'server:status') {
            setStatus(msg.payload as ServerStatus);
          } else if (msg.type === 'player:join' || msg.type === 'player:leave') {
            void api.getServerStatus().then(setStatus).catch(() => undefined);
          } else if (msg.type === 'activity:new') {
            const item = msg.payload as PublicActivityItem;
            setActivity((prev) => [item, ...prev].slice(0, 20));
          } else if (msg.type === 'user:linked' || msg.type === 'user:unlinked') {
            void refreshMe();
          }
        } catch {
          // Ignore malformed WS frames
        }
      };

      ws.onclose = () => {
        setWsConnected(false);
        if (!closed) {
          const delay = reconnectDelay.current;
          reconnectDelay.current = Math.min(reconnectDelay.current * 2, 30000);
          timer = setTimeout(connect, delay);
        }
      };
    };

    connect();
    const pollFallback = setInterval(() => {
      void refreshStatus();
    }, 60_000);

    return () => {
      closed = true;
      if (timer) clearTimeout(timer);
      clearInterval(pollFallback);
      ws?.close();
    };
  }, [token, refreshMe, refreshStatus]);

  return (
    <LiveStatusContext.Provider value={{ status, activity, wsConnected, loading, error, refreshStatus }}>
      {children}
    </LiveStatusContext.Provider>
  );
}

export function useLiveStatus() {
  const ctx = useContext(LiveStatusContext);
  if (!ctx) throw new Error('useLiveStatus must be used within LiveStatusProvider');
  return ctx;
}
