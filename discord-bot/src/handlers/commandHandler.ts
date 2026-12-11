import { MessageFlags, REST, Routes, type Interaction } from 'discord.js';
import { allCommands, commandMap } from '../commands/index.js';
import type { BotEnv } from '../config/env.js';
import { BackendApiError, type BackendClient } from '../services/backendClient.js';
import { COLORS, createEmbed } from '../utils/format.js';

export async function registerSlashCommands(env: BotEnv): Promise<number> {
  const rest = new REST({ version: '10' }).setToken(env.DISCORD_TOKEN);
  const body = allCommands.map((c) => c.data.toJSON());

  if (env.DISCORD_GUILD_ID) {
    await rest.put(Routes.applicationGuildCommands(env.DISCORD_CLIENT_ID, env.DISCORD_GUILD_ID), { body });
    console.log(`[Commands] Registered ${body.length} guild slash commands for guild ${env.DISCORD_GUILD_ID}`);
  } else {
    await rest.put(Routes.applicationCommands(env.DISCORD_CLIENT_ID), { body });
    console.log(`[Commands] Registered ${body.length} global slash commands`);
  }
  return body.length;
}

export async function handleInteraction(interaction: Interaction, ctx: { backend: BackendClient; env: BotEnv }) {
  if (interaction.isButton() && interaction.customId.startsWith('vespera_unlink_cancel:')) {
    const parts = interaction.customId.split(':');
    const txId = parts[1];
    const ownerDiscordId = parts[2];
    if (!ownerDiscordId || interaction.user.id !== ownerDiscordId) {
      await interaction.reply({
        content: 'You are not authorized to cancel another user’s unlink request.',
        flags: MessageFlags.Ephemeral,
      }).catch(() => undefined);
      return;
    }
    try {
      await ctx.backend.cancelUnlink(ownerDiscordId, txId);
      await interaction.update({
        embeds: [
          createEmbed('Unlink Cancelled', COLORS.slate).setDescription(
            'Your pending unlink request was cancelled. Your Minecraft account remains linked.'
          ),
        ],
        components: [],
      });
    } catch (err) {
      await interaction.reply({
        embeds: [
          createEmbed('Cancel Failed', COLORS.rose).setDescription(
            err instanceof Error ? err.message : 'Unable to cancel pending unlink request.'
          ),
        ],
        flags: MessageFlags.Ephemeral,
      }).catch(() => undefined);
    }
    return;
  }

  if (!interaction.isChatInputCommand()) return;

  const command = commandMap.get(interaction.commandName);
  if (!command) return;

  try {
    await command.execute(interaction, ctx);
  } catch (err) {
    const userMessage =
      err instanceof BackendApiError
        ? err.message
        : err instanceof Error && err.name === 'AbortError'
          ? 'The central backend is waking up or timed out. Please try again in a few seconds.'
          : 'An unexpected error occurred while processing this command.';

    console.error(`[CommandError] /${interaction.commandName}:`, err instanceof Error ? err.message : err);
    await ctx.backend.reportLog('error', 'discord_command_error', `/${interaction.commandName}: ${userMessage}`);

    const embed = createEmbed('Command Error', COLORS.rose).setDescription(userMessage);
    if (interaction.deferred || interaction.replied) {
      await interaction.editReply({ embeds: [embed] }).catch(() => undefined);
    } else {
      await interaction.reply({ embeds: [embed], flags: MessageFlags.Ephemeral }).catch(() => undefined);
    }
  }
}
