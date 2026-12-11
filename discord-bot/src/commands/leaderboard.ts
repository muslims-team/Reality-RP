import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed, formatDuration } from '../utils/format.js';
import type { SlashCommand } from './types.js';

const METRIC_LABELS: Record<string, string> = {
  playtime: 'Total Playtime',
  kills: 'Player Kills',
  mob_kills: 'Mob Kills',
  blocks_broken: 'Blocks Mined',
  blocks_placed: 'Blocks Placed',
};

export const leaderboardCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('leaderboard')
    .setDescription('View the top 10 Minecraft players')
    .addStringOption((opt) =>
      opt
        .setName('metric')
        .setDescription('Ranking statistic')
        .addChoices(
          { name: 'Playtime', value: 'playtime' },
          { name: 'Player Kills', value: 'kills' },
          { name: 'Mob Kills', value: 'mob_kills' },
          { name: 'Blocks Mined', value: 'blocks_broken' },
          { name: 'Blocks Placed', value: 'blocks_placed' }
        )
    ),

  async execute(interaction, { backend, env }) {
    await interaction.deferReply();
    const metric = interaction.options.getString('metric') || 'playtime';
    const data = await backend.getLeaderboard(metric, 10);

    const lines = data.players.map((p) => {
      let value = '';
      if (metric === 'playtime') value = formatDuration(p.totalPlaytimeSeconds);
      else if (metric === 'kills') value = `${p.kills.toLocaleString()} kills`;
      else if (metric === 'mob_kills') value = `${p.mobKills.toLocaleString()} mobs`;
      else if (metric === 'blocks_broken') value = `${p.blocksBroken.toLocaleString()} mined`;
      else value = `${p.blocksPlaced.toLocaleString()} placed`;

      const dot = p.isOnline ? '🟢' : '▫️';
      return `${dot} **#${p.rank}** **${p.username}** — ${value}`;
    });

    const embed = createEmbed(`Leaderboard — ${METRIC_LABELS[metric] || metric}`, COLORS.amber)
      .setURL(`${env.websiteBase}/leaderboard`)
      .setDescription(lines.length > 0 ? lines.join('\n') : 'No player records yet.');

    await interaction.editReply({ embeds: [embed] });
  },
};
