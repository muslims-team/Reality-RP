import { MessageFlags, SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const unlinkCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('unlink')
    .setDescription('Unlink your Discord account from your Minecraft account')
    .addStringOption((opt) =>
      opt
        .setName('code')
        .setDescription('Optional 5-minute DM confirmation code to complete a pending unlink request')
        .setRequired(false)
    ),

  async execute(interaction, { backend }) {
    await interaction.deferReply({ flags: MessageFlags.Ephemeral });
    const code = interaction.options.getString('code')?.trim();

    if (code) {
      const result = await backend.confirmUnlink(interaction.user.id, code);
      const embed = createEmbed('Account Unlinked', COLORS.emerald).setDescription(
        `Your Discord account has been securely unlinked from **${result.playerUsername}**.\nActive authentication sessions have been invalidated.`
      );
      await interaction.editReply({ embeds: [embed] });
      return;
    }

    await backend.unlink(interaction.user.id);
    const embed = createEmbed('Account Unlinked', COLORS.amber).setDescription(
      'Your Discord account has been unlinked from your Minecraft account.'
    );
    await interaction.editReply({ embeds: [embed] });
  },
};
