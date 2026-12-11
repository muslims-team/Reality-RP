import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const helpCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('help')
    .setDescription('View available commands and ecosystem guide'),

  async execute(interaction, { env }) {
    const embed = createEmbed('Vespera Ecosystem — Commands', COLORS.sky)
      .setDescription(`Website: ${env.websiteBase} • Server IP: \`${env.MC_SERVER_IP}\``)
      .addFields(
        {
          name: 'Server & Players',
          value: [
            '`/mcstatus` — Live server status, TPS, version, and uptime',
            '`/players` — List online players in real time',
            '`/serverinfo` — Server totals and connection details',
            '`/player` — Detailed player statistics and rank',
            '`/playtime` — Quick playtime check for you or a friend',
            '`/leaderboard` — Top 10 players across metrics',
          ].join('\n'),
        },
        {
          name: 'Account Linking',
          value: [
            '`/link` — Generate a code to run `/link <CODE>` in Minecraft',
            '`/link code:MC-XXXXXX` — Verify a code generated in Minecraft',
            '`/unlink` — Disconnect your Minecraft account',
          ].join('\n'),
        },
        {
          name: 'Administration (Manage Server)',
          value: [
            '`/setup` — Configure Discord channels, linked role, auth roles, and relay toggles',
            '`/authlookup` — Inspect a user’s Minecraft link and role verification status',
          ].join('\n'),
        }
      );

    await interaction.reply({ embeds: [embed] });
  },
};
