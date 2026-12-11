import { useState } from 'react';
import { mcAvatarUrl } from '../../lib/format';

export function PlayerAvatar({
  uuid,
  username,
  size = 40,
  className = '',
}: {
  uuid: string;
  username: string;
  size?: number;
  className?: string;
}) {
  const [failed, setFailed] = useState(false);

  if (failed || !uuid) {
    return (
      <div
        style={{ width: size, height: size }}
        className={`inline-flex shrink-0 items-center justify-center rounded border border-white/10 bg-slate-800 font-mono text-xs font-semibold text-emerald-300 ${className}`}
        aria-hidden="true"
      >
        {username.slice(0, 2).toUpperCase()}
      </div>
    );
  }

  return (
    <img
      src={mcAvatarUrl(uuid, Math.max(size * 2, 64))}
      alt={`${username}'s Minecraft avatar`}
      width={size}
      height={size}
      loading="lazy"
      onError={() => setFailed(true)}
      className={`shrink-0 rounded border border-white/10 bg-slate-900 object-cover ${className}`}
    />
  );
}
