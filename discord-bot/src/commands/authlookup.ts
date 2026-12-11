import { MessageFlags, PermissionFlagsBits, SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const authLookupCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('authlookup')
    .setDescription('Administrative lookup of a player or Discord member link and role verification status')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addUserOption((opt) =>
      opt.setName('discord_user').setDescription('Discord member to look up')
    )
    .addStringOption((opt) =>
      opt.setName('minecraft').setDescription('Minecraft username or UUID to look up')
    ),

  async execute(interaction, { backend }) {
    await interaction.deferReply({ flags: MessageFlags.Ephemeral });

    const targetUser = interaction.options.getUser('discord_user');
    const minecraft = interaction.options.getString('minecraft')?.trim();
    const identifier = targetUser?.id || minecraft;

    if (!identifier) {
      await interaction.editReply({
        embeds: [
          createEmbed('Missing Lookup Target', COLORS.amber).setDescription(
            'Provide either `discord_user` or `minecraft` username/UUID.'
          ),
        ],
      });
      return;
    }

    const res = await backend.authLookup(identifier);
    if (!res.found || !res.link) {
      await interaction.editReply({
        embeds: [
          createEmbed('No Account Link Found', COLORS.slate).setDescription(
            `No linked account record was found for \`${identifier}\`.`
          ),
        ],
      });
      return;
    }

    const link = res.link;
    const color = link.lastVerificationStatus === 'verified' ? COLORS.emerald : COLORS.amber;
    const embed = createEmbed('Account Auth Lookup', color).addFields(
      { name: 'Minecraft Player', value: `**${link.playerUsername}**\n\`${link.playerUuid}\``, inline: true },
      { name: 'Discord Account', value: `@${link.discordUsername}\n<@${link.discordId}>`, inline: true },
      { name: 'Link Status', value: `${link.linkStatus.toUpperCase()} (via \`${link.linkedVia}\`)`, inline: true },
      { name: 'Verification Status', value: `\`${link.lastVerificationStatus}\``, inline: true },
      {
        name: 'In Discord Guild',
        value: link.discordInGuild === null ? 'Unknown' : link.discordInGuild ? 'Yes' : 'No',
        inline: true,
      },
      { name: 'Last Verified', value: link.lastVerifiedAt ?? 'Never', inline: true }
    );

    await interaction.editReply({ embeds: [embed] });
  },
};
