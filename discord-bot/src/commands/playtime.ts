import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed, formatDuration, playerAvatarUrl } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const playtimeCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('playtime')
    .setDescription('Check total tracked playtime for yourself or another player')
    .addStringOption((opt) => opt.setName('username').setDescription('Minecraft username'))
    .addUserOption((opt) => opt.setName('member').setDescription('Discord member with a linked account')),

  async execute(interaction, { backend }) {
    await interaction.deferReply();
    const username = interaction.options.getString('username');
    const member = interaction.options.getUser('member');

    let profile;
    if (username) {
      profile = await backend.getPlayer(username);
    } else {
      const targetId = member?.id ?? interaction.user.id;
      const linked = await backend.getLinkedPlayerByDiscordId(targetId);
      if (!linked.player) {
        const msg = member
          ? `${member.username} does not have a linked Minecraft account.`
          : 'You have not linked a Minecraft account yet. Run `/link` to connect.';
        await interaction.editReply({
          embeds: [createEmbed('Not Linked', COLORS.amber).setDescription(msg)],
        });
        return;
      }
      profile = await backend.getPlayer(linked.player.uuid);
    }

    const embed = createEmbed(`${profile.username} — Playtime`, COLORS.emerald)
      .setThumbnail(playerAvatarUrl(profile.uuid))
      .addFields(
        { name: 'Total Playtime', value: formatDuration(profile.totalPlaytimeSeconds), inline: true },
        { name: 'Leaderboard Rank', value: `#${profile.leaderboardPosition}`, inline: true },
        { name: 'Sessions Joined', value: profile.totalJoins.toLocaleString(), inline: true },
        { name: 'Status', value: profile.isOnline ? '🟢 Online now' : '⚫ Offline', inline: true }
      );

    await interaction.editReply({ embeds: [embed] });
  },
};
