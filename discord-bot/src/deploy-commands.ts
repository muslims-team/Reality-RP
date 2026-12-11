import { loadBotEnv } from './config/env.js';
import { registerSlashCommands } from './handlers/commandHandler.js';

async function main() {
  const env = loadBotEnv();
  const count = await registerSlashCommands(env);
  console.log(`Successfully deployed ${count} slash commands.`);
}

main().catch((err) => {
  console.error('Failed to deploy commands:', err);
  process.exit(1);
});
