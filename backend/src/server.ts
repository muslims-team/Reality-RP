import http from 'node:http';
import { createApp } from './app.js';
import { env } from './config/env.js';
import { createDatabase } from './db/client.js';
import { runMigrations } from './db/migrations.js';
import { seedDatabase } from './db/seed.js';
import { logger } from './utils/logger.js';

async function bootstrap() {
  const db = await createDatabase(env.DATABASE_URL);
  await runMigrations(db);
  await seedDatabase(db, env);

  const { app, hub, services } = createApp({ db, env });
  const server = http.createServer(app);

  server.on('upgrade', (request, socket, head) => {
    hub.handleUpgrade(request, socket, head);
  });

  // Periodic watchdog to mark MC server offline if heartbeats stop (e.g. free host shutdown/crash)
  const watchdogTimer = setInterval(() => {
    services.serverService.checkHeartbeatTimeout().catch((err) => {
      logger.error('Heartbeat watchdog check failed', { error: err instanceof Error ? err.message : String(err) });
    });
  }, 15_000);

  // Periodic cleanup of expired OAuth states & link codes
  const cleanupTimer = setInterval(async () => {
    const now = new Date().toISOString();
    try {
      await db.execute('DELETE FROM oauth_states WHERE expires_at < ?', [now]);
      await db.execute('DELETE FROM link_codes WHERE expires_at < ? AND used_at IS NULL', [now]);
    } catch (err) {
      logger.warn('Cleanup task failed', { error: err instanceof Error ? err.message : String(err) });
    }
  }, 10 * 60_000);

  server.listen(env.PORT, () => {
    logger.info(`Backend server listening on port ${env.PORT}`, {
      env: env.NODE_ENV,
      corsOrigins: env.corsOrigins,
    });
  });

  const shutdown = async (signal: string) => {
    logger.info(`Received ${signal}, shutting down gracefully...`);
    clearInterval(watchdogTimer);
    clearInterval(cleanupTimer);
    hub.close();
    server.close(async () => {
      await db.close();
      process.exit(0);
    });
    setTimeout(() => process.exit(1), 8000).unref();
  };

  process.on('SIGINT', () => shutdown('SIGINT'));
  process.on('SIGTERM', () => shutdown('SIGTERM'));
}

bootstrap().catch((err) => {
  logger.error('Fatal startup error', { error: err instanceof Error ? err.message : String(err) });
  process.exit(1);
});
