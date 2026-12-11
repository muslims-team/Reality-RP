import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed, formatDuration } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const playersCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('players')
    .setDescription('List all players currently online on the Minecraft server'),

  async execute(interaction, { backend }) {
    await interaction.deferReply();
    const status = await backend.getStatus();

    if (!status.online) {
      const embed = createEmbed(`${status.serverName} — Online Players`, COLORS.rose).setDescription(
        'The Minecraft server is currently offline.'
      );
      await interaction.editReply({ embeds: [embed] });
      return;
    }

    const list = status.onlinePlayersList;
    const lines =
      list.length > 0
        ? list.slice(0, 30).map((p, idx) => {
            const elapsed = p.sessionStartedAt
              ? formatDuration(Math.floor((Date.now() - new Date(p.sessionStartedAt).getTime()) / 1000))
              : '0s';
            const worldTag = p.world ? ` • \`${p.world}\`` : '';
            const discordTag = p.discordTag ? ` (@${p.discordTag})` : '';
            return `\`${String(idx + 1).padStart(2, '0')}.\` **${p.username}**${discordTag}${worldTag} — ${elapsed}`;
          })
        : ['No players are currently online.'];

    const embed = createEmbed(
      `Online Players (${status.playersOnline} / ${status.maxPlayers})`,
      COLORS.emerald
    ).setDescription(lines.join('\n'));

    if (list.length > 30) {
      embed.addFields({ name: 'More', value: `And ${list.length - 30} more players online.` });
    }

    await interaction.editReply({ embeds: [embed] });
  },
};
