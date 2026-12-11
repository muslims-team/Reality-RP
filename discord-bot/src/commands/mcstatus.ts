import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed, formatDuration } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const mcstatusCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('mcstatus')
    .setDescription('Check live Minecraft server status, player count, TPS, and uptime'),

  async execute(interaction, { backend }) {
    await interaction.deferReply();
    const status = await backend.getStatus();

    const embed = createEmbed(
      `${status.serverName} — Server Status`,
      status.online ? COLORS.emerald : COLORS.rose
    )
      .setDescription(status.motd || 'Survival Multiplayer Server')
      .addFields(
        { name: 'State', value: status.online ? '🟢 Online' : '🔴 Offline', inline: true },
        {
          name: 'Players',
          value: `${status.playersOnline} / ${status.maxPlayers}`,
          inline: true,
        },
        {
          name: 'Version',
          value: `${status.software} ${status.version}`,
          inline: true,
        },
        { name: 'Server IP', value: `\`${status.serverIp}\``, inline: true },
        {
          name: 'TPS',
          value: status.online && status.tps !== null ? status.tps.toFixed(2) : 'N/A',
          inline: true,
        },
        {
          name: 'Uptime',
          value: status.online ? formatDuration(status.uptimeSeconds) : 'Offline',
          inline: true,
        }
      );

    await interaction.editReply({ embeds: [embed] });
  },
};
