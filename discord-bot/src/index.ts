import { Client, Events, GatewayIntentBits, Partials } from 'discord.js';
import { loadBotEnv } from './config/env.js';
import { handleInteraction, registerSlashCommands } from './handlers/commandHandler.js';
import { attachEventHandlers } from './handlers/eventHandler.js';
import { BackendClient } from './services/backendClient.js';

async function bootstrap() {
  const env = loadBotEnv();
  const backend = new BackendClient(env);

  if (env.AUTO_DEPLOY_COMMANDS) {
    await registerSlashCommands(env).catch((err) => {
      console.warn('[Startup] Slash command auto-deploy failed:', err instanceof Error ? err.message : err);
    });
  }

  const client = new Client({
    intents: [
      GatewayIntentBits.Guilds,
      GatewayIntentBits.GuildMembers,
      GatewayIntentBits.GuildMessages,
      GatewayIntentBits.DirectMessages,
      GatewayIntentBits.MessageContent,
    ],
    partials: [Partials.Channel],
  });

  attachEventHandlers(client, backend, env);

  client.on(Events.InteractionCreate, (interaction) => {
    void handleInteraction(interaction, { backend, env });
  });

  client.on(Events.Error, (err) => {
    console.error('[Discord] Client error:', err.message);
    void backend.reportLog('error', 'discord_client_error', err.message);
  });

  await client.login(env.DISCORD_TOKEN);

  const shutdown = () => {
    console.log('[Discord] Shutting down...');
    backend.close();
    client.destroy();
    process.exit(0);
  };

  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

bootstrap().catch((err) => {
  console.error('[Discord] Fatal startup error:', err);
  process.exit(1);
});
