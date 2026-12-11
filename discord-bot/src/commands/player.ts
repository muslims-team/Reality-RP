import { SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed, formatDuration, playerAvatarUrl } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const playerCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('player')
    .setDescription('View Minecraft player statistics and profile details')
    .addStringOption((opt) =>
      opt.setName('username').setDescription('Minecraft username or UUID (omit to look up your linked account)')
    )
    .addUserOption((opt) =>
      opt.setName('discord_user').setDescription('Look up the Minecraft account linked to a Discord member')
    ),

  async execute(interaction, { backend, env }) {
    await interaction.deferReply();
    const username = interaction.options.getString('username');
    const targetDiscord = interaction.options.getUser('discord_user');

    let profile;
    if (username) {
      profile = await backend.getPlayer(username);
    } else {
      const discordId = targetDiscord?.id ?? interaction.user.id;
      const linked = await backend.getLinkedPlayerByDiscordId(discordId);
      if (!linked.player) {
        const msg = targetDiscord
          ? `${targetDiscord.username} has not linked a Minecraft account yet.`
          : 'You have not linked a Minecraft account yet. Run `/link` to connect your account.';
        await interaction.editReply({
          embeds: [createEmbed('Account Not Linked', COLORS.amber).setDescription(msg)],
        });
        return;
      }
      profile = await backend.getPlayer(linked.player.uuid);
    }

    const embed = createEmbed(
      `${profile.username} — Player Profile`,
      profile.isOnline ? COLORS.emerald : COLORS.slate
    )
      .setThumbnail(playerAvatarUrl(profile.uuid))
      .setURL(`${env.websiteBase}/players/${encodeURIComponent(profile.username)}`)
      .addFields(
        { name: 'Status', value: profile.isOnline ? '🟢 Online' : '⚫ Offline', inline: true },
        { name: 'Playtime', value: formatDuration(profile.totalPlaytimeSeconds), inline: true },
        { name: 'Rank', value: `#${profile.leaderboardPosition}`, inline: true },
        { name: 'Kills / Deaths', value: `${profile.kills} / ${profile.deaths} (K/D ${profile.kdRatio})`, inline: true },
        { name: 'Mob Kills', value: profile.mobKills.toLocaleString(), inline: true },
        { name: 'Total Joins', value: profile.totalJoins.toLocaleString(), inline: true },
        { name: 'Blocks Mined', value: profile.blocksBroken.toLocaleString(), inline: true },
        { name: 'Blocks Placed', value: profile.blocksPlaced.toLocaleString(), inline: true },
        {
          name: 'Discord Link',
          value: profile.linkedAccount.isLinked
            ? profile.linkedAccount.discord
              ? `@${profile.linkedAccount.discord.username}`
              : 'Linked (Private)'
            : 'Unlinked',
          inline: true,
        }
      );

    await interaction.editReply({ embeds: [embed] });
  },
};
