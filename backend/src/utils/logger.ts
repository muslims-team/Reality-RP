const LEVEL_WEIGHT: Record<string, number> = {
  debug: 10,
  info: 20,
  warn: 30,
  error: 40,
};

const SENSITIVE_KEYS = new Set([
  'token',
  'access_token',
  'refresh_token',
  'secret',
  'password',
  'authorization',
  'cookie',
  'apiKey',
  'api_key',
  'pluginKey',
  'botKey',
  'jwt',
  'code',
]);

function redactValue(value: unknown, depth = 0): unknown {
  if (depth > 4 || value === null || value === undefined) return value;
  if (typeof value === 'string') {
    return value.length > 240 ? `${value.slice(0, 240)}...[truncated]` : value;
  }
  if (Array.isArray(value)) {
    return value.slice(0, 20).map((item) => redactValue(item, depth + 1));
  }
  if (typeof value === 'object') {
    const out: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(value as Record<string, unknown>)) {
      if (SENSITIVE_KEYS.has(k) || SENSITIVE_KEYS.has(k.toLowerCase())) {
        out[k] = '[REDACTED]';
      } else {
        out[k] = redactValue(v, depth + 1);
      }
    }
    return out;
  }
  return value;
}

export class Logger {
  constructor(private readonly minLevel: string = process.env.LOG_LEVEL || 'info') {}

  private shouldLog(level: string): boolean {
    return (LEVEL_WEIGHT[level] ?? 20) >= (LEVEL_WEIGHT[this.minLevel] ?? 20);
  }

  private write(level: 'debug' | 'info' | 'warn' | 'error', message: string, meta?: Record<string, unknown>) {
    if (!this.shouldLog(level)) return;
    if (process.env.NODE_ENV === 'test' && level !== 'error') return;
    const entry = {
      ts: new Date().toISOString(),
      level,
      message,
      ...(meta ? { meta: redactValue(meta) } : {}),
    };
    const line = JSON.stringify(entry);
    if (level === 'error') {
      console.error(line);
    } else if (level === 'warn') {
      console.warn(line);
    } else {
      console.log(line);
    }
  }

  debug(message: string, meta?: Record<string, unknown>) {
    this.write('debug', message, meta);
  }
  info(message: string, meta?: Record<string, unknown>) {
    this.write('info', message, meta);
  }
  warn(message: string, meta?: Record<string, unknown>) {
    this.write('warn', message, meta);
  }
  error(message: string, meta?: Record<string, unknown>) {
    this.write('error', message, meta);
  }
}

export const logger = new Logger();
