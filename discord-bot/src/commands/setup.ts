import { ChannelType, MessageFlags, PermissionFlagsBits, SlashCommandBuilder } from 'discord.js';
import { COLORS, createEmbed } from '../utils/format.js';
import type { SlashCommand } from './types.js';

export const setupCommand: SlashCommand = {
  data: new SlashCommandBuilder()
    .setName('setup')
    .setDescription('Configure Discord channels and relay settings for the Minecraft ecosystem')
    .setDefaultMemberPermissions(PermissionFlagsBits.ManageGuild)
    .addSubcommand((sub) =>
      sub
        .setName('channels')
        .setDescription('Set target channels and linked role')
        .addChannelOption((opt) =>
          opt
            .setName('chat')
            .setDescription('Two-way Minecraft ↔ Discord chat channel')
            .addChannelTypes(ChannelType.GuildText)
        )
        .addChannelOption((opt) =>
          opt
            .setName('logs')
            .setDescription('Player join/leave notifications channel')
            .addChannelTypes(ChannelType.GuildText)
        )
        .addChannelOption((opt) =>
          opt
            .setName('status')
            .setDescription('Server online/offline status notifications channel')
            .addChannelTypes(ChannelType.GuildText)
        )
        .addChannelOption((opt) =>
          opt
            .setName('announcements')
            .setDescription('Website news and event announcements channel')
            .addChannelTypes(ChannelType.GuildText)
        )
        .addChannelOption((opt) =>
          opt
            .setName('admin_logs')
            .setDescription('Error and integration alert channel')
            .addChannelTypes(ChannelType.GuildText)
        )
        .addRoleOption((opt) =>
          opt.setName('linked_role').setDescription('Role automatically granted when a user links their account')
        )
    )
    .addSubcommand((sub) =>
      sub
        .setName('toggles')
        .setDescription('Toggle chat, join/leave, status relays, and chat link requirement')
        .addBooleanOption((opt) => opt.setName('relay_chat').setDescription('Relay chat between Discord and Minecraft'))
        .addBooleanOption((opt) => opt.setName('relay_joins_leaves').setDescription('Post join/leave notifications'))
        .addBooleanOption((opt) => opt.setName('relay_status').setDescription('Post server start/stop notifications'))
        .addBooleanOption((opt) =>
          opt.setName('require_link_for_chat').setDescription('Require linked MC account to chat from Discord')
        )
    )
    .addSubcommand((sub) =>
      sub
        .setName('auth')
        .setDescription('Configure Discord server role verification requirements for Minecraft access')
        .addRoleOption((opt) =>
          opt.setName('required_role').setDescription('Add or set a Discord role required to join the server')
        )
        .addStringOption((opt) =>
          opt
            .setName('match_mode')
            .setDescription('Whether players need ANY of the configured roles or ALL of them')
            .addChoices({ name: 'Any one role (OR)', value: 'any' }, { name: 'All roles (AND)', value: 'all' })
        )
        .addBooleanOption((opt) =>
          opt.setName('clear_roles').setDescription('Clear all configured required roles')
        )
        .addBooleanOption((opt) =>
          opt.setName('use_current_guild').setDescription('Bind verification checks to this Discord server')
        )
    )
    .addSubcommand((sub) => sub.setName('view').setDescription('View current integration channel configuration')),

  async execute(interaction, { backend }) {
    await interaction.deferReply({ flags: MessageFlags.Ephemeral });
    const subcommand = interaction.options.getSubcommand();

    if (subcommand === 'view') {
      const cfg = await backend.getConfig(true);
      const fmt = (id: string | null) => (id ? `<#${id}>` : 'Not set');
      const requiredRolesText =
        cfg.requiredRoleIds && cfg.requiredRoleIds.length > 0
          ? cfg.requiredRoleIds.map((r) => `<@&${r}>`).join(', ')
          : 'None (env/plugin defaults apply)';
      const embed = createEmbed('Current Bot Configuration', COLORS.slate).addFields(
        { name: 'Chat Bridge', value: fmt(cfg.chatChannelId), inline: true },
        { name: 'Join / Leave Logs', value: fmt(cfg.logsChannelId), inline: true },
        { name: 'Status Alerts', value: fmt(cfg.statusChannelId), inline: true },
        { name: 'Announcements', value: fmt(cfg.announcementsChannelId), inline: true },
        { name: 'Admin Error Logs', value: fmt(cfg.adminLogChannelId), inline: true },
        { name: 'Linked Role', value: cfg.linkedRoleId ? `<@&${cfg.linkedRoleId}>` : 'Not set', inline: true },
        {
          name: 'Auth Verification',
          value: `Guild: ${cfg.discordGuildId ?? 'Env default'} | Mode: **${cfg.roleMatchMode.toUpperCase()}**\nRequired Roles: ${requiredRolesText}`,
        },
        {
          name: 'Relays',
          value: `Chat: ${cfg.relayChat ? 'ON' : 'OFF'} | Joins: ${cfg.relayJoinsLeaves ? 'ON' : 'OFF'} | Status: ${cfg.relayStatusChanges ? 'ON' : 'OFF'} | Link Req: ${cfg.requireLinkForDiscordChat ? 'ON' : 'OFF'}`,
        }
      );
      await interaction.editReply({ embeds: [embed] });
      return;
    }

    if (subcommand === 'auth') {
      const cfg = await backend.getConfig(true);
      const patch: Record<string, unknown> = {};
      const requiredRole = interaction.options.getRole('required_role');
      const matchMode = interaction.options.getString('match_mode');
      const clearRoles = interaction.options.getBoolean('clear_roles');
      const useCurrentGuild = interaction.options.getBoolean('use_current_guild');

      if (clearRoles) {
        patch.requiredRoleIds = [];
      } else if (requiredRole) {
        const next = new Set(cfg.requiredRoleIds || []);
        next.add(requiredRole.id);
        patch.requiredRoleIds = [...next];
      }
      if (matchMode === 'any' || matchMode === 'all') {
        patch.roleMatchMode = matchMode;
      }
      if (useCurrentGuild && interaction.guildId) {
        patch.discordGuildId = interaction.guildId;
      }

      const updated = await backend.updateConfig(patch);
      const rolesDisplay =
        updated.requiredRoleIds.length > 0 ? updated.requiredRoleIds.map((r) => `<@&${r}>`).join(', ') : 'None';
      await interaction.editReply({
        embeds: [
          createEmbed('Auth Verification Updated', COLORS.emerald).setDescription(
            `Guild: \`${updated.discordGuildId ?? 'Env default'}\`\nMatch Mode: **${updated.roleMatchMode.toUpperCase()}**\nRequired Roles: ${rolesDisplay}`
          ),
        ],
      });
      return;
    }

    if (subcommand === 'channels') {
      const patch: Record<string, string | null> = {};
      const chat = interaction.options.getChannel('chat');
      const logs = interaction.options.getChannel('logs');
      const status = interaction.options.getChannel('status');
      const announcements = interaction.options.getChannel('announcements');
      const adminLogs = interaction.options.getChannel('admin_logs');
      const linkedRole = interaction.options.getRole('linked_role');

      if (chat) patch.chatChannelId = chat.id;
      if (logs) patch.logsChannelId = logs.id;
      if (status) patch.statusChannelId = status.id;
      if (announcements) patch.announcementsChannelId = announcements.id;
      if (adminLogs) patch.adminLogChannelId = adminLogs.id;
      if (linkedRole) patch.linkedRoleId = linkedRole.id;

      const updated = await backend.updateConfig(patch);
      await interaction.editReply({
        embeds: [
          createEmbed('Channels Updated', COLORS.emerald).setDescription(
            `Saved configuration.\nChat: ${updated.chatChannelId ? `<#${updated.chatChannelId}>` : 'Not set'}\nLogs: ${updated.logsChannelId ? `<#${updated.logsChannelId}>` : 'Not set'}\nStatus: ${updated.statusChannelId ? `<#${updated.statusChannelId}>` : 'Not set'}\nAnnouncements: ${updated.announcementsChannelId ? `<#${updated.announcementsChannelId}>` : 'Not set'}`
          ),
        ],
      });
      return;
    }

    if (subcommand === 'toggles') {
      const patch: Record<string, boolean> = {};
      const rc = interaction.options.getBoolean('relay_chat');
      const rj = interaction.options.getBoolean('relay_joins_leaves');
      const rs = interaction.options.getBoolean('relay_status');
      const reqLink = interaction.options.getBoolean('require_link_for_chat');

      if (rc !== null) patch.relayChat = rc;
      if (rj !== null) patch.relayJoinsLeaves = rj;
      if (rs !== null) patch.relayStatusChanges = rs;
      if (reqLink !== null) patch.requireLinkForDiscordChat = reqLink;

      const updated = await backend.updateConfig(patch);
      await interaction.editReply({
        embeds: [
          createEmbed('Relay Toggles Updated', COLORS.emerald).setDescription(
            `Chat Relay: **${updated.relayChat}**\nJoin/Leave: **${updated.relayJoinsLeaves}**\nStatus Alerts: **${updated.relayStatusChanges}**\nRequire Link for Chat: **${updated.requireLinkForDiscordChat}**`
          ),
        ],
      });
    }
  },
};
