import { authLookupCommand } from './authlookup.js';
import { helpCommand } from './help.js';
import { leaderboardCommand } from './leaderboard.js';
import { linkCommand } from './link.js';
import { mcstatusCommand } from './mcstatus.js';
import { playerCommand } from './player.js';
import { playersCommand } from './players.js';
import { playtimeCommand } from './playtime.js';
import { serverinfoCommand } from './serverinfo.js';
import { setupCommand } from './setup.js';
import type { SlashCommand } from './types.js';
import { unlinkCommand } from './unlink.js';

export const allCommands: SlashCommand[] = [
  mcstatusCommand,
  playersCommand,
  serverinfoCommand,
  playerCommand,
  leaderboardCommand,
  linkCommand,
  unlinkCommand,
  playtimeCommand,
  helpCommand,
  setupCommand,
  authLookupCommand,
];

export const commandMap = new Map<string, SlashCommand>(allCommands.map((cmd) => [cmd.data.name, cmd]));
