import dotenv from 'dotenv';
import { z } from 'zod';

dotenv.config();

const envSchema = z.object({
  DISCORD_TOKEN: z.string().min(1, 'DISCORD_TOKEN is required'),
  DISCORD_CLIENT_ID: z.string().min(1, 'DISCORD_CLIENT_ID is required'),
  DISCORD_GUILD_ID: z.string().optional().default(''),
  BACKEND_URL: z.string().url().default('http://localhost:4000'),
  BOT_API_KEY: z.string().min(8, 'BOT_API_KEY must be at least 8 characters'),
  WEBSITE_URL: z.string().url().default('http://localhost:5173'),
  MC_SERVER_IP: z.string().default('play.vespera.gg'),
  AUTO_DEPLOY_COMMANDS: z
    .string()
    .optional()
    .default('true')
    .transform((v) => v.toLowerCase() !== 'false'),
});

export function loadBotEnv(overrides: Record<string, string | undefined> = {}) {
  const merged = { ...process.env, ...overrides };
  const parsed = envSchema.safeParse(merged);
  if (!parsed.success) {
    const details = parsed.error.issues.map((i) => `${i.path.join('.')}: ${i.message}`).join('; ');
    throw new Error(`Invalid Discord bot configuration: ${details}`);
  }
  const data = parsed.data;
  const backendBase = data.BACKEND_URL.replace(/\/$/, '');
  const wsBase = backendBase.replace(/^http/i, 'ws');
  return {
    ...data,
    backendBase,
    wsUrl: `${wsBase}/ws/bot`,
    websiteBase: data.WEBSITE_URL.replace(/\/$/, ''),
  };
}

export type BotEnv = ReturnType<typeof loadBotEnv>;
