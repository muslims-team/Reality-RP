import fs from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import type { DatabaseSync as DatabaseSyncType } from 'node:sqlite';
import type { ConnectionOptions } from 'node:tls';
import { fileURLToPath } from 'node:url';
import { Pool, type PoolClient } from 'pg';
import { logger } from '../utils/logger.js';

/**
 * TLS settings that may appear in DATABASE_URL. pg parses them itself and the
 * parsed value replaces the `ssl` object given to the Pool. So an `sslmode` in
 * the URL silently drops our CA and host name checks, and the connection then
 * fails with "self-signed certificate in certificate chain" against providers
 * that use a private CA (Supabase). We remove them and control TLS explicitly.
 */
const SSL_URL_PARAMS = new Set(['sslmode', 'ssl', 'sslcert', 'sslkey', 'sslrootcert']);

/** Bundled public root CA of Supabase (no private key inside). */
const SUPABASE_CA_FILE = 'supabase-prod-ca-2021.crt';

function querySegments(raw: string): string[] {
  const start = raw.indexOf('?');
  if (start === -1) return [];
  return raw.slice(start + 1).split('&');
}

function queryParam(raw: string, name: string): string | undefined {
  for (const segment of querySegments(raw)) {
    const [key, value = ''] = segment.split('=');
    if (key.toLowerCase() === name) return decodeURIComponent(value).toLowerCase();
  }
  return undefined;
}

/** Removes the TLS query parameters and keeps every other part of the URL as is. */
function stripSslParams(raw: string): string {
  const start = raw.indexOf('?');
  if (start === -1) return raw;
  const kept = querySegments(raw).filter((segment) => {
    if (!segment) return false;
    const key = segment.split('=')[0].toLowerCase();
    return !SSL_URL_PARAMS.has(key);
  });
  return kept.length > 0 ? `${raw.slice(0, start)}?${kept.join('&')}` : raw.slice(0, start);
}

/** Host name only. Credentials and query values are never read here. */
function hostnameOf(raw: string): string {
  const schemeEnd = raw.indexOf('://');
  if (schemeEnd === -1) return '';
  const authority = raw.slice(schemeEnd + 3).split(/[/?#]/)[0];
  const hostPort = authority.slice(authority.lastIndexOf('@') + 1);
  return hostPort.replace(/:\d+$/, '').toLowerCase();
}

function isSupabaseHost(hostname: string): boolean {
  return (
    hostname.endsWith('.supabase.com') ||
    hostname.endsWith('.supabase.co') ||
    hostname.endsWith('.supabase.net')
  );
}

function bundledSupabaseCa(): string | undefined {
  // Same folder for src/ (tsx) and dist/ (compiled): backend/certs.
  const file = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../certs', SUPABASE_CA_FILE);
  return fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : undefined;
}

function loadCaCertificate(isSupabase: boolean): string | undefined {
  const inline = process.env.DATABASE_SSL_CA;
  if (inline && inline.trim()) return inline.replace(/\\n/g, '\n');

  const fromFile = process.env.DATABASE_SSL_CA_PATH;
  if (fromFile && fromFile.trim()) return fs.readFileSync(path.resolve(fromFile.trim()), 'utf8');

  return isSupabase ? bundledSupabaseCa() : undefined;
}

/**
 * Verify the server certificate and its host name. A CA supplied here replaces
 * the system trust store, so it is added only for the providers that need it.
 */
function buildSslOptions(isSupabase: boolean): ConnectionOptions {
  const ca = loadCaCertificate(isSupabase);
  if (isSupabase && !ca) {
    logger.warn('Supabase CA certificate not found; falling back to the system trust store', {
      hint: `Keep backend/certs/${SUPABASE_CA_FILE} present, or set DATABASE_SSL_CA_PATH.`,
    });
  }
  return { rejectUnauthorized: true, ...(ca ? { ca } : {}) };
}

/**
 * node:sqlite is loaded only when a SQLite URL is used. Production (Koyeb) runs
 * PostgreSQL, and older Node releases do not expose node:sqlite at all, so a
 * top-level require would crash the process before the database is opened.
 */
function loadSqlite(): typeof import('node:sqlite') {
  const require = createRequire(import.meta.url);
  try {
    return require('node:sqlite') as typeof import('node:sqlite');
  } catch (err) {
    throw new Error(
      'SQLite database requested but node:sqlite is not available on this Node version ' +
        `(${err instanceof Error ? err.message : String(err)}). ` +
        'Set DATABASE_URL to a postgresql:// URL, or run Node 24+.'
    );
  }
}

export type DbDialect = 'sqlite' | 'postgres';

export interface DbExecutor {
  readonly dialect: DbDialect;
  query<T = Record<string, unknown>>(sql: string, params?: unknown[]): Promise<T[]>;
  queryOne<T = Record<string, unknown>>(sql: string, params?: unknown[]): Promise<T | null>;
  execute(sql: string, params?: unknown[]): Promise<{ changes: number }>;
  execRaw(sql: string): Promise<void>;
}

export interface Database extends DbExecutor {
  transaction<T>(fn: (tx: DbExecutor) => Promise<T>): Promise<T>;
  healthCheck(): Promise<boolean>;
  close(): Promise<void>;
}

function toPgPlaceholders(sql: string): string {
  let index = 0;
  let inSingleQuote = false;
  let out = '';
  for (let i = 0; i < sql.length; i++) {
    const ch = sql[i];
    if (ch === "'") {
      if (inSingleQuote && sql[i + 1] === "'") {
        out += "''";
        i++;
        continue;
      }
      inSingleQuote = !inSingleQuote;
      out += ch;
    } else if (ch === '?' && !inSingleQuote) {
      index++;
      out += `$${index}`;
    } else {
      out += ch;
    }
  }
  return out;
}

class SqliteExecutor implements DbExecutor {
  readonly dialect: DbDialect = 'sqlite';
  constructor(protected readonly db: DatabaseSyncType) {}

  async query<T = Record<string, unknown>>(sql: string, params: unknown[] = []): Promise<T[]> {
    const stmt = this.db.prepare(sql);
    return stmt.all(...params) as T[];
  }

  async queryOne<T = Record<string, unknown>>(sql: string, params: unknown[] = []): Promise<T | null> {
    const stmt = this.db.prepare(sql);
    const row = stmt.get(...params);
    return (row as T | undefined) ?? null;
  }

  async execute(sql: string, params: unknown[] = []): Promise<{ changes: number }> {
    const stmt = this.db.prepare(sql);
    const result = stmt.run(...params);
    return { changes: Number(result.changes ?? 0) };
  }

  async execRaw(sql: string): Promise<void> {
    this.db.exec(sql);
  }
}

class SqliteDatabase extends SqliteExecutor implements Database {
  private txChain: Promise<void> = Promise.resolve();

  static open(databaseUrl: string): SqliteDatabase {
    let filePath = databaseUrl;
    if (databaseUrl.startsWith('file:')) {
      filePath = databaseUrl.slice('file:'.length);
    }
    if (filePath !== ':memory:') {
      const resolved = path.resolve(process.cwd(), filePath);
      fs.mkdirSync(path.dirname(resolved), { recursive: true });
      filePath = resolved;
    }
    const { DatabaseSync } = loadSqlite();
    const db = new DatabaseSync(filePath);
    db.exec('PRAGMA foreign_keys = ON;');
    if (filePath !== ':memory:') {
      db.exec('PRAGMA journal_mode = WAL;');
      db.exec('PRAGMA busy_timeout = 5000;');
    }
    logger.info('SQLite database initialized', { path: filePath === ':memory:' ? ':memory:' : 'local-file' });
    return new SqliteDatabase(db);
  }

  async transaction<T>(fn: (tx: DbExecutor) => Promise<T>): Promise<T> {
    // Serialize SQLite transactions inside this process to avoid nested BEGIN errors
    let release!: () => void;
    const prev = this.txChain;
    this.txChain = new Promise<void>((resolve) => {
      release = resolve;
    });
    await prev;
    try {
      this.db.exec('BEGIN IMMEDIATE;');
      try {
        const result = await fn(this);
        this.db.exec('COMMIT;');
        return result;
      } catch (err) {
        try {
          this.db.exec('ROLLBACK;');
        } catch {
          // ignore rollback error
        }
        throw err;
      }
    } finally {
      release();
    }
  }

  async healthCheck(): Promise<boolean> {
    const row = await this.queryOne<{ ok: number }>('SELECT 1 AS ok');
    return row?.ok === 1;
  }

  async close(): Promise<void> {
    this.db.close();
  }
}

class PostgresClientExecutor implements DbExecutor {
  readonly dialect: DbDialect = 'postgres';
  constructor(private readonly client: Pool | PoolClient) {}

  async query<T = Record<string, unknown>>(sql: string, params: unknown[] = []): Promise<T[]> {
    const res = await this.client.query(toPgPlaceholders(sql), params);
    return res.rows as T[];
  }

  async queryOne<T = Record<string, unknown>>(sql: string, params: unknown[] = []): Promise<T | null> {
    const res = await this.client.query(toPgPlaceholders(sql), params);
    return (res.rows[0] as T | undefined) ?? null;
  }

  async execute(sql: string, params: unknown[] = []): Promise<{ changes: number }> {
    const res = await this.client.query(toPgPlaceholders(sql), params);
    return { changes: res.rowCount ?? 0 };
  }

  async execRaw(sql: string): Promise<void> {
    await this.client.query(sql);
  }
}

class PostgresDatabase extends PostgresClientExecutor implements Database {
  constructor(private readonly pool: Pool) {
    super(pool);
  }

  static async open(databaseUrl: string): Promise<PostgresDatabase> {
    const hostname = hostnameOf(databaseUrl);
    const sslMode = queryParam(databaseUrl, 'sslmode');
    const isSupabase = isSupabaseHost(hostname);

    const sslDisabled = sslMode === 'disable' || process.env.PG_SSL === 'false';
    const sslRequested =
      sslMode !== undefined ||
      queryParam(databaseUrl, 'ssl') === 'true' ||
      process.env.PG_SSL === 'true';
    const needsSsl = !sslDisabled && (isSupabase || sslRequested);

    const pool = new Pool({
      connectionString: stripSslParams(databaseUrl),
      max: 10,
      idleTimeoutMillis: 30000,
      connectionTimeoutMillis: 10000,
      ...(needsSsl ? { ssl: buildSslOptions(isSupabase) } : {}),
    });

    await pool.query('SELECT 1');
    logger.info('PostgreSQL database pool connected', {
      host: hostname,
      ssl: needsSsl ? 'verify-full' : 'off',
    });
    return new PostgresDatabase(pool);
  }

  async transaction<T>(fn: (tx: DbExecutor) => Promise<T>): Promise<T> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const tx = new PostgresClientExecutor(client);
      const result = await fn(tx);
      await client.query('COMMIT');
      return result;
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }

  async healthCheck(): Promise<boolean> {
    const row = await this.queryOne<{ ok: number }>('SELECT 1 AS ok');
    return Number(row?.ok) === 1;
  }

  async close(): Promise<void> {
    await this.pool.end();
  }
}

export async function createDatabase(databaseUrl: string): Promise<Database> {
  if (databaseUrl.startsWith('postgres://') || databaseUrl.startsWith('postgresql://')) {
    return PostgresDatabase.open(databaseUrl);
  }
  return SqliteDatabase.open(databaseUrl);
}
