import type { IncomingMessage } from 'node:http';
import type { Duplex } from 'node:stream';
import jwt from 'jsonwebtoken';
import { WebSocketServer, WebSocket } from 'ws';
import type { AppEnv } from '../config/env.js';
import { timingSafeEqualStr } from '../utils/crypto.js';
import { logger } from '../utils/logger.js';

export interface WsEvent {
  type: string;
  payload: unknown;
  ts?: string;
}

interface ClientMeta {
  channel: 'public' | 'plugin' | 'bot';
  userId?: string;
  isAlive: boolean;
}

export class RealtimeHub {
  private readonly wss = new WebSocketServer({ noServer: true, maxPayload: 64 * 1024 });
  private readonly clients = new Map<WebSocket, ClientMeta>();
  private pluginLastSeenAt: string | null = null;
  private botLastSeenAt: string | null = null;
  private pingTimer: NodeJS.Timeout | null = null;

  constructor(private readonly env: AppEnv) {
    this.wss.on('connection', (ws: WebSocket, meta: ClientMeta) => {
      this.clients.set(ws, meta);
      if (meta.channel === 'plugin') {
        this.pluginLastSeenAt = new Date().toISOString();
      } else if (meta.channel === 'bot') {
        this.botLastSeenAt = new Date().toISOString();
      }

      ws.on('pong', () => {
        const m = this.clients.get(ws);
        if (m) m.isAlive = true;
        if (m?.channel === 'plugin') this.pluginLastSeenAt = new Date().toISOString();
        if (m?.channel === 'bot') this.botLastSeenAt = new Date().toISOString();
      });

      ws.on('message', (raw) => {
        const m = this.clients.get(ws);
        if (!m) return;
        if (m.channel === 'plugin') this.pluginLastSeenAt = new Date().toISOString();
        if (m.channel === 'bot') this.botLastSeenAt = new Date().toISOString();
        try {
          const parsed = JSON.parse(raw.toString('utf8')) as { type?: string };
          if (parsed?.type === 'ping') {
            this.send(ws, { type: 'pong', payload: { ts: new Date().toISOString() } });
          }
        } catch {
          // Ignore malformed client pings
        }
      });

      ws.on('close', () => {
        this.clients.delete(ws);
      });

      ws.on('error', (err) => {
        logger.warn('WebSocket client error', { channel: meta.channel, error: err.message });
        this.clients.delete(ws);
      });

      this.send(ws, {
        type: 'connected',
        payload: { channel: meta.channel, serverTime: new Date().toISOString() },
      });
    });

    this.pingTimer = setInterval(() => {
      for (const [ws, meta] of this.clients.entries()) {
        if (!meta.isAlive) {
          this.clients.delete(ws);
          ws.terminate();
          continue;
        }
        meta.isAlive = false;
        ws.ping();
      }
    }, 30000);
  }

  handleUpgrade(request: IncomingMessage, socket: Duplex, head: Buffer) {
    const url = new URL(request.url || '/', 'http://localhost');
    const pathname = url.pathname;

    if (pathname === '/ws/public') {
      let userId: string | undefined;
      const token = url.searchParams.get('token');
      if (token) {
        try {
          const decoded = jwt.verify(token, this.env.JWT_SECRET) as { sub?: string };
          userId = decoded.sub;
        } catch {
          // Allow anonymous public stream even if token expired
        }
      }
      this.wss.handleUpgrade(request, socket, head, (ws) => {
        this.wss.emit('connection', ws, { channel: 'public', userId, isAlive: true } satisfies ClientMeta);
      });
      return;
    }

    if (pathname === '/ws/plugin') {
      const key = String(request.headers['x-plugin-key'] || '');
      if (!key || !timingSafeEqualStr(key, this.env.PLUGIN_API_KEY)) {
        socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
        socket.destroy();
        return;
      }
      this.wss.handleUpgrade(request, socket, head, (ws) => {
        this.wss.emit('connection', ws, { channel: 'plugin', isAlive: true } satisfies ClientMeta);
      });
      return;
    }

    if (pathname === '/ws/bot') {
      const key = String(request.headers['x-bot-key'] || '');
      if (!key || !timingSafeEqualStr(key, this.env.BOT_API_KEY)) {
        socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
        socket.destroy();
        return;
      }
      this.wss.handleUpgrade(request, socket, head, (ws) => {
        this.wss.emit('connection', ws, { channel: 'bot', isAlive: true } satisfies ClientMeta);
      });
      return;
    }

    socket.write('HTTP/1.1 404 Not Found\r\n\r\n');
    socket.destroy();
  }

  private send(ws: WebSocket, event: WsEvent) {
    if (ws.readyState !== WebSocket.OPEN) return;
    ws.send(JSON.stringify({ ...event, ts: event.ts ?? new Date().toISOString() }));
  }

  broadcastPublic(type: string, payload: unknown) {
    for (const [ws, meta] of this.clients.entries()) {
      if (meta.channel === 'public') {
        this.send(ws, { type, payload });
      }
    }
  }

  sendToUser(userId: string, type: string, payload: unknown) {
    for (const [ws, meta] of this.clients.entries()) {
      if (meta.channel === 'public' && meta.userId === userId) {
        this.send(ws, { type, payload });
      }
    }
  }

  sendToPlugin(type: string, payload: unknown): number {
    let delivered = 0;
    for (const [ws, meta] of this.clients.entries()) {
      if (meta.channel === 'plugin' && ws.readyState === WebSocket.OPEN) {
        this.send(ws, { type, payload });
        delivered++;
      }
    }
    return delivered;
  }

  sendToBot(type: string, payload: unknown): number {
    let delivered = 0;
    for (const [ws, meta] of this.clients.entries()) {
      if (meta.channel === 'bot' && ws.readyState === WebSocket.OPEN) {
        this.send(ws, { type, payload });
        delivered++;
      }
    }
    return delivered;
  }

  getHealth() {
    let publicClients = 0;
    let pluginConnections = 0;
    let botConnections = 0;
    for (const [, meta] of this.clients.entries()) {
      if (meta.channel === 'public') publicClients++;
      if (meta.channel === 'plugin') pluginConnections++;
      if (meta.channel === 'bot') botConnections++;
    }
    return {
      publicClients,
      pluginConnected: pluginConnections > 0,
      pluginConnections,
      pluginLastSeenAt: this.pluginLastSeenAt,
      botConnected: botConnections > 0,
      botConnections,
      botLastSeenAt: this.botLastSeenAt,
    };
  }

  close() {
    if (this.pingTimer) clearInterval(this.pingTimer);
    for (const ws of this.clients.keys()) {
      ws.close();
    }
    this.wss.close();
  }
}
