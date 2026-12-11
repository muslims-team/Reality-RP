import { MessageFlags, SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const linkCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('link')
    .setDescription('Link your Discord account with your Minecraft account')
    .addStringOption((opt) =>
      opt
        .setName('code')
        .setDescription('Optional MC-XXXXXX verification code generated in Minecraft via /link')
        .setRequired(false)
    ),

  async execute(interaction, { backend, env }) {
    await interaction.deferReply({ flags: MessageFlags.Ephemeral });

    const code = interaction.options.getString('code')?.trim();
    const profile = {
      discordId: interaction.user.id,
      username: interaction.user.username,
      globalName: interaction.user.globalName,
      avatar: interaction.user.avatar,
    };

    if (code) {
      const result = await backend.verifyLink(profile, code);
      const embed = createEmbed('Accounts Linked', COLORS.emerald).setDescription(
        `Your Discord account is now verified and linked to Minecraft player **${result.playerUsername}**.\n\nView your dashboard at ${env.websiteBase}/dashboard`
      );
      await interaction.editReply({ embeds: [embed] });
      return;
    }

    const initiated = await backend.initiateLink(profile);
    const embed = createEmbed('Link Your Minecraft Account', COLORS.sky)
      .setDescription(
        [
          'Join the Minecraft server and run the command below within **10 minutes**:',
          `\`\`\`${initiated.command}\`\`\``,
          `Server IP: \`${env.MC_SERVER_IP}\``,
          '',
          'Alternatively, run `/link` in-game without arguments to receive a code and enter it here with `/link code:<CODE>`.',
        ].join('\n')
      );

    await interaction.editReply({ embeds: [embed] });
  },
};
