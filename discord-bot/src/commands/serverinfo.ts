import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed, formatDuration } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const serverinfoCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('serverinfo')
    .setDescription('View Minecraft server details, lifetime statistics, and website links'),

  async execute(interaction, { backend, env }) {
    await interaction.deferReply();
    const status = await backend.getStatus();

    const embed = createEmbed(
      `${status.serverName} — Server Information`,
      status.online ? COLORS.emerald : COLORS.slate
    )
      .setDescription(`Connect using \`${status.serverIp}\` on **${status.software} ${status.version}**.`)
      .addFields(
        { name: 'Server IP', value: `\`${status.serverIp}\``, inline: true },
        { name: 'Edition & Version', value: `${status.software} ${status.version}`, inline: true },
        { name: 'Status', value: status.online ? `Online (${status.playersOnline}/${status.maxPlayers})` : 'Offline', inline: true },
        { name: 'Unique Players', value: status.stats.totalPlayers.toLocaleString(), inline: true },
        { name: 'Total Playtime', value: formatDuration(status.stats.totalPlaytimeSeconds), inline: true },
        { name: 'Blocks Mined', value: status.stats.totalBlocksBroken.toLocaleString(), inline: true },
        { name: 'Website Portal', value: env.websiteBase, inline: false }
      );

    await interaction.editReply({ embeds: [embed] });
  },
};
