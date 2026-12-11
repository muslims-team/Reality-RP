import dotenv from 'dotenv';
import { z } from 'zod';

dotenv.config();

const envSchema = z.object({
  PORT: z.coerce.number().int().min(1).max(65535).default(4000),
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  LOG_LEVEL: z.enum(['debug', 'info', 'warn', 'error']).default('info'),
  DATABASE_URL: z.string().min(1).default('file:./data/vespera.db'),
  FRONTEND_URL: z.string().url().default('http://localhost:5173'),
  CORS_ORIGINS: z.string().default('http://localhost:5173'),
  JWT_SECRET: z.string().min(16).default('dev-only-jwt-secret-change-in-production-32chars'),
  JWT_EXPIRES_IN: z.string().default('7d'),
  PLUGIN_API_KEY: z.string().min(8).default('dev-plugin-key-change-me'),
  BOT_API_KEY: z.string().min(8).default('dev-bot-key-change-me'),
  DISCORD_CLIENT_ID: z.string().default(''),
  DISCORD_CLIENT_SECRET: z.string().default(''),
  DISCORD_REDIRECT_URI: z.string().default('http://localhost:4000/api/auth/discord/callback'),
  DISCORD_GUILD_ID: z.string().default(''),
  DISCORD_REQUIRED_ROLE_IDS: z.string().default(''),
  DISCORD_ROLE_MATCH_MODE: z.enum(['any', 'all']).default('any'),
  DISCORD_INVITE_URL: z.string().default('https://discord.gg/vespera'),
  MOJANG_SESSION_URL: z.string().url().default('https://sessionserver.mojang.com'),
  ADMIN_DISCORD_IDS: z.string().default(''),
  MC_SERVER_NAME: z.string().default('Vespera SMP'),
  MC_SERVER_IP: z.string().default('play.vespera.gg'),
  MC_SERVER_VERSION: z.string().default('26.1.2'),
  MC_SERVER_SOFTWARE: z.string().default('Paper'),
  HEARTBEAT_TIMEOUT_SECONDS: z.coerce.number().int().min(30).max(600).default(90),
});

export function loadEnv(overrides: Record<string, string | undefined> = {}) {
  const merged = { ...process.env, ...overrides };
  const parsed = envSchema.safeParse(merged);
  if (!parsed.success) {
    const issues = parsed.error.issues.map((i) => `${i.path.join('.')}: ${i.message}`).join('; ');
    throw new Error(`Invalid environment configuration: ${issues}`);
  }
  const data = parsed.data;
  const corsOrigins = data.CORS_ORIGINS.split(',')
    .map((s) => s.trim())
    .filter(Boolean);
  const adminDiscordIds = new Set(
    data.ADMIN_DISCORD_IDS.split(',')
      .map((s) => s.trim())
      .filter(Boolean)
  );
  const discordRequiredRoleIds = data.DISCORD_REQUIRED_ROLE_IDS.split(',')
    .map((s) => s.trim())
    .filter(Boolean);
  return {
    ...data,
    corsOrigins: Array.from(new Set([data.FRONTEND_URL, ...corsOrigins])),
    adminDiscordIds,
    discordRequiredRoleIds,
    isProduction: data.NODE_ENV === 'production',
  };
}

export type AppEnv = ReturnType<typeof loadEnv>;
export const env = loadEnv();
