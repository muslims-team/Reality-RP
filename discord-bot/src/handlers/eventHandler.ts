import {
  ActionRowBuilder,
  ActivityType,
  ButtonBuilder,
  ButtonStyle,
  Events,
  type Client,
  type GuildMember,
  type Message,
  type PartialGuildMember,
  type TextBasedChannel,
} from 'discord.js';
import type { BotEnv } from '../config/env.js';
import { BackendApiError, type BackendClient } from '../services/backendClient.js';
import { COLORS, createEmbed, formatDuration, playerAvatarUrl } from '../utils/format.js';

function isSendableTextChannel(channel: unknown): channel is TextBasedChannel & { send: Function } {
  return Boolean(channel && typeof (channel as { send?: unknown }).send === 'function');
}

export function attachEventHandlers(client: Client, backend: BackendClient, env: BotEnv) {
  const updatePresence = async () => {
    try {
      const status = await backend.getStatus();
      const text = status.online
        ? `${status.playersOnline}/${status.maxPlayers} on ${status.serverIp}`
        : `Offline • ${status.serverIp}`;
      client.user?.setActivity(text, { type: ActivityType.Watching });
    } catch {
      // Backend might be sleeping; skip quietly
    }
  };

  client.once(Events.ClientReady, async (readyClient) => {
    console.log(`[Discord] Logged in as ${readyClient.user.tag}`);
    backend.connectWebSocket();
    await updatePresence();
    setInterval(updatePresence, 60_000).unref();
  });

  // Discord -> Minecraft Chat Relay + DM Unlink Confirmation
  client.on(Events.MessageCreate, async (message: Message) => {
    if (message.author.bot || message.webhookId) return;
    if (!message.content || message.content.trim().length === 0) return;

    if (!message.inGuild()) {
      const trimmed = message.content.trim();
      if (/^cancel$/i.test(trimmed)) {
        try {
          await backend.cancelUnlink(message.author.id);
          await message.reply({
            embeds: [createEmbed('Unlink Cancelled', COLORS.slate).setDescription('Your pending unlink request has been cancelled.')],
          });
        } catch (err) {
          if (err instanceof BackendApiError && err.code === 'NO_PENDING_UNLINK') {
            return;
          }
          await message.reply({
            embeds: [createEmbed('Cancel Failed', COLORS.rose).setDescription(err instanceof Error ? err.message : 'Unable to cancel unlink.')],
          }).catch(() => undefined);
        }
        return;
      }

      if (/^[A-Za-z0-9-]{6,16}$/.test(trimmed)) {
        try {
          const result = await backend.confirmUnlink(message.author.id, trimmed);
          await message.reply({
            embeds: [
              createEmbed('Account Unlinked', COLORS.emerald).setDescription(
                `Your Discord account has been securely unlinked from **${result.playerUsername}**.\nActive authentication sessions have been invalidated.`
              ),
            ],
          });
        } catch (err) {
          if (err instanceof BackendApiError && err.code === 'NO_PENDING_UNLINK') {
            return;
          }
          const msg = err instanceof Error ? err.message : 'Invalid or expired confirmation code.';
          await message.reply({
            embeds: [createEmbed('Unlink Verification Failed', COLORS.rose).setDescription(msg)],
          }).catch(() => undefined);
        }
      }
      return;
    }

    try {
      const config = await backend.getConfig();
      if (!config.relayChat || !config.chatChannelId || message.channelId !== config.chatChannelId) return;

      await backend.relayDiscordChat({
        discordId: message.author.id,
        discordUsername: message.author.username,
        displayName: message.member?.displayName || message.author.globalName || message.author.username,
        message: message.cleanContent.slice(0, 400),
      });
    } catch (err) {
      if (err instanceof BackendApiError && err.code === 'LINK_REQUIRED') {
        await message.reply({
          content: 'You must link your Minecraft account (`/link`) before chatting into the server.',
          allowedMentions: { repliedUser: false },
        }).then((m) => setTimeout(() => m.delete().catch(() => undefined), 8000)).catch(() => undefined);
        return;
      }
      console.warn('[ChatRelay] Failed to relay Discord message:', err instanceof Error ? err.message : err);
    }
  });

  // Live Discord Guild Role & Membership Synchronization
  const pushMemberState = async (member: GuildMember | PartialGuildMember, inGuild: boolean) => {
    const config = await backend.getConfig().catch(() => null);
    const targetGuild = config?.discordGuildId || env.DISCORD_GUILD_ID;
    if (targetGuild && member.guild.id !== targetGuild) return;

    await backend.reportMemberState({
      discordId: member.id,
      guildId: member.guild.id,
      inGuild,
      roleIds: inGuild ? [...member.roles.cache.keys()] : [],
      username: member.user?.username,
      globalName: member.user?.globalName,
      avatar: member.user?.avatar,
    });
  };

  client.on(Events.GuildMemberUpdate, async (oldMember, newMember) => {
    if (!oldMember.roles.cache.equals(newMember.roles.cache)) {
      await pushMemberState(newMember, true);
    }
  });

  client.on(Events.GuildMemberRemove, async (member) => {
    await pushMemberState(member, false);
  });

  client.on(Events.GuildMemberAdd, async (member) => {
    await pushMemberState(member, true);
  });

  // Backend WebSocket Events -> Discord Channels
  backend.on('ws_event', async (event: { type: string; payload: Record<string, unknown> }) => {
    try {
      const config = await backend.getConfig();

      if (event.type === 'mc:chat' && config.relayChat && config.chatChannelId) {
        const ch = await client.channels.fetch(config.chatChannelId).catch(() => null);
        if (isSendableTextChannel(ch)) {
          const username = String(event.payload.username || 'Player');
          const msg = String(event.payload.message || '');
          await ch.send({
            content: `**[MC] ${username}:** ${msg}`,
            allowedMentions: { parse: [] },
          });
        }
      }

      if (event.type === 'mc:join' && config.relayJoinsLeaves && config.logsChannelId) {
        const ch = await client.channels.fetch(config.logsChannelId).catch(() => null);
        if (isSendableTextChannel(ch)) {
          const username = String(event.payload.username || 'Player');
          const uuid = String(event.payload.uuid || '');
          const embed = createEmbed(`${username} joined the server`, COLORS.emerald).setThumbnail(
            playerAvatarUrl(uuid)
          );
          await ch.send({ embeds: [embed] });
        }
        await updatePresence();
      }

      if (event.type === 'mc:leave' && config.relayJoinsLeaves && config.logsChannelId) {
        const ch = await client.channels.fetch(config.logsChannelId).catch(() => null);
        if (isSendableTextChannel(ch)) {
          const username = String(event.payload.username || 'Player');
          const uuid = String(event.payload.uuid || '');
          const dur = Number(event.payload.sessionDurationSeconds || 0);
          const embed = createEmbed(`${username} left the server`, COLORS.slate)
            .setDescription(`Session duration: **${formatDuration(dur)}**`)
            .setThumbnail(playerAvatarUrl(uuid));
          await ch.send({ embeds: [embed] });
        }
        await updatePresence();
      }

      if (event.type === 'mc:status' && config.relayStatusChanges && config.statusChannelId) {
        const ch = await client.channels.fetch(config.statusChannelId).catch(() => null);
        if (isSendableTextChannel(ch)) {
          const online = Boolean(event.payload.online);
          const embed = createEmbed(
            online ? 'Minecraft Server Online' : 'Minecraft Server Offline',
            online ? COLORS.emerald : COLORS.rose
          ).setDescription(
            online
              ? `Server is now online on **Paper ${String(event.payload.version || '26.1.2')}** (\`${env.MC_SERVER_IP}\`).`
              : 'The Minecraft server is now offline.'
          );
          await ch.send({ embeds: [embed] });
        }
        await updatePresence();
      }

      if (event.type === 'news:published' && config.announcementsChannelId) {
        const ch = await client.channels.fetch(config.announcementsChannelId).catch(() => null);
        if (isSendableTextChannel(ch)) {
          const title = String(event.payload.title || 'New Announcement');
          const summary = String(event.payload.summary || '');
          const slug = String(event.payload.slug || '');
          const category = String(event.payload.category || 'announcement').toUpperCase();
          const embed = createEmbed(`[${category}] ${title}`, COLORS.amber)
            .setDescription(summary)
            .setURL(`${env.websiteBase}/news/${encodeURIComponent(slug)}`);
          await ch.send({ embeds: [embed] });
        }
      }

      if (event.type === 'link:completed') {
        const targetGuild = config.discordGuildId || env.DISCORD_GUILD_ID;
        const discordId = String(event.payload.discordId || '');
        if (config.linkedRoleId && targetGuild && discordId) {
          const guild = await client.guilds.fetch(targetGuild).catch(() => null);
          if (guild) {
            const member = await guild.members.fetch(discordId).catch(() => null);
            if (member) await member.roles.add(config.linkedRoleId).catch(() => undefined);
          }
        }
        const logChId = config.adminLogChannelId || config.logsChannelId;
        if (logChId) {
          const ch = await client.channels.fetch(logChId).catch(() => null);
          if (isSendableTextChannel(ch)) {
            const mcName = String(event.payload.playerUsername || 'Player');
            const dcName = String(event.payload.discordUsername || discordId);
            await ch.send({
              embeds: [
                createEmbed('Account Linked', COLORS.emerald).setDescription(
                  `Linked **${mcName}** ↔ Discord **@${dcName}** (<@${discordId}>).`
                ),
              ],
            }).catch(() => undefined);
          }
        }
      }

      if (event.type === 'link:revoked') {
        const targetGuild = config.discordGuildId || env.DISCORD_GUILD_ID;
        const discordId = String(event.payload.discordId || '');
        if (config.linkedRoleId && targetGuild && discordId) {
          const guild = await client.guilds.fetch(targetGuild).catch(() => null);
          if (guild) {
            const member = await guild.members.fetch(discordId).catch(() => null);
            if (member) await member.roles.remove(config.linkedRoleId).catch(() => undefined);
          }
        }
        const logChId = config.adminLogChannelId || config.logsChannelId;
        if (logChId && discordId) {
          const ch = await client.channels.fetch(logChId).catch(() => null);
          if (isSendableTextChannel(ch)) {
            const mcName = String(event.payload.playerUsername || event.payload.playerUuid || 'Minecraft Account');
            await ch.send({
              embeds: [
                createEmbed('Account Unlinked', COLORS.amber).setDescription(
                  `Unlinked **${mcName}** from <@${discordId}>.`
                ),
              ],
            }).catch(() => undefined);
          }
        }
      }

      if (event.type === 'bot:check_member_roles') {
        const requestId = String(event.payload.requestId || '');
        const discordId = String(event.payload.discordId || '');
        const guildId = String(event.payload.guildId || '');
        if (!requestId || !discordId || !guildId) return;

        try {
          const guild = await client.guilds.fetch(guildId);
          const member = await guild.members.fetch({ user: discordId, force: true }).catch((err: { code?: number }) => {
            if (err?.code === 10007 || err?.code === 10013) return null;
            throw err;
          });
          await backend.reportRoleCheckResult({
            requestId,
            discordId,
            guildId,
            inGuild: Boolean(member),
            roleIds: member ? [...member.roles.cache.keys()] : [],
            username: member?.user.username,
            globalName: member?.user.globalName,
            avatar: member?.user.avatar,
          });
        } catch (err) {
          await backend.reportRoleCheckResult({
            requestId,
            discordId,
            guildId,
            inGuild: false,
            roleIds: [],
            error: err instanceof Error ? err.message : 'Failed to inspect Discord guild member',
          });
        }
      }

      if (event.type === 'unlink:send_dm') {
        const transactionId = String(event.payload.transactionId || '');
        const discordId = String(event.payload.discordId || '');
        const playerUsername = String(event.payload.playerUsername || 'Minecraft Account');
        const code = String(event.payload.code || '');
        if (!transactionId || !discordId || !code) return;

        try {
          const user = await client.users.fetch(discordId);
          const embed = createEmbed('Confirm Minecraft Account Unlink', COLORS.amber).setDescription(
            [
              `An unlink request was initiated for Minecraft account **${playerUsername}**.`,
              '',
              `Your single-use confirmation code (expires in **5 minutes**):`,
              `\`\`\`${code}\`\`\``,
              'Reply directly to this DM with the confirmation code above to complete unlinking, or click **Cancel Unlink** below.',
            ].join('\n')
          );
          const row = new ActionRowBuilder<ButtonBuilder>().addComponents(
            new ButtonBuilder()
              .setCustomId(`vespera_unlink_cancel:${transactionId}:${discordId}`)
              .setLabel('Cancel Unlink')
              .setStyle(ButtonStyle.Secondary)
          );
          await user.send({ embeds: [embed], components: [row] });
          await backend.reportUnlinkDmStatus(transactionId, true);
        } catch (err) {
          const msg = err instanceof Error ? err.message : 'Could not send DM';
          await backend.reportUnlinkDmStatus(
            transactionId,
            false,
            `Failed to send confirmation DM (${msg}). Enable Direct Messages from server members and retry.`
          );
        }
      }

      if (event.type === 'admin:log' && config.adminLogChannelId) {
        const ch = await client.channels.fetch(config.adminLogChannelId).catch(() => null);
        if (isSendableTextChannel(ch)) {
          const level = String(event.payload.level || 'warn').toUpperCase();
          const msg = String(event.payload.message || '');
          const embed = createEmbed(
            `System ${level}: ${String(event.payload.eventType || 'event')}`,
            level === 'ERROR' ? COLORS.rose : COLORS.amber
          ).setDescription(msg);
          await ch.send({ embeds: [embed] });
        }
      }
    } catch (err) {
      console.warn('[EventRelay] Failed handling backend event:', err instanceof Error ? err.message : err);
    }
  });
}
