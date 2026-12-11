import { EmbedBuilder, type ColorResolvable } from 'discord.js';

export const COLORS = {
  emerald: 0x10b981 as ColorResolvable,
  amber: 0xf59e0b as ColorResolvable,
  rose: 0xf43f5e as ColorResolvable,
  slate: 0x334155 as ColorResolvable,
  sky: 0x0ea5e9 as ColorResolvable,
} as const;

export function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds));
  const days = Math.floor(s / 86400);
  const hours = Math.floor((s % 86400) / 3600);
  const minutes = Math.floor((s % 3600) / 60);
  if (days > 0) return `${days}d ${hours}h ${minutes}m`;
  if (hours > 0) return `${hours}h ${minutes}m`;
  if (minutes > 0) return `${minutes}m`;
  return `${s}s`;
}

export function createEmbed(title: string, color: ColorResolvable = COLORS.emerald): EmbedBuilder {
  return new EmbedBuilder()
    .setTitle(title)
    .setColor(color)
    .setTimestamp()
    .setFooter({ text: 'Vespera SMP Ecosystem' });
}

export function playerAvatarUrl(uuid: string): string {
  return `https://mc-heads.net/avatar/${encodeURIComponent(uuid)}/64`;
}
