import { describe, expect, it } from 'vitest';
import { allCommands } from '../src/commands/index.js';
import { loadBotEnv } from '../src/config/env.js';
import { formatDuration } from '../src/utils/format.js';

describe('Discord Bot Commands & Config', () => {
  it('registers all required slash commands with valid Discord JSON payloads', () => {
    const names = allCommands.map((c) => c.data.name);
    expect(names).toEqual(
      expect.arrayContaining([
        'mcstatus',
        'players',
        'serverinfo',
        'player',
        'leaderboard',
        'link',
        'unlink',
        'playtime',
        'help',
        'setup',
        'authlookup',
      ])
    );
    for (const cmd of allCommands) {
      const json = cmd.data.toJSON();
      expect(json.name).toBeTruthy();
      expect(json.description).toBeTruthy();
    }
  });

  it('formats durations cleanly', () => {
    expect(formatDuration(45)).toBe('45s');
    expect(formatDuration(3660)).toBe('1h 1m');
    expect(formatDuration(90060)).toBe('1d 1h 1m');
  });

  it('validates bot environment configuration', () => {
    const env = loadBotEnv({
      DISCORD_TOKEN: 'token',
      DISCORD_CLIENT_ID: '123456',
      BOT_API_KEY: 'super-secret-bot-key',
      BACKEND_URL: 'https://api.example.com/',
    });
    expect(env.backendBase).toBe('https://api.example.com');
    expect(env.wsUrl).toBe('wss://api.example.com/ws/bot');
  });
});
