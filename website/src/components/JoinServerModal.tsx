import { Server, ShieldCheck, Terminal } from 'lucide-react';
import { CopyButton } from './ui/CopyButton';
import { Modal } from './ui/Modal';

export function JoinServerModal({
  open,
  onClose,
  serverIp,
  version,
  software,
  discordInviteUrl,
}: {
  open: boolean;
  onClose: () => void;
  serverIp: string;
  version: string;
  software: string;
  discordInviteUrl: string;
}) {
  return (
    <Modal open={open} onClose={onClose} title="Join Vespera SMP">
      <div className="space-y-4 text-sm text-slate-300">
        <p className="text-slate-400">
          Connect using Minecraft Java Edition <strong className="text-white">{version}</strong> ({software}).
        </p>

        <div className="rounded border border-white/10 bg-[#080A0F] p-3.5">
          <div className="flex items-center justify-between gap-3">
            <div>
              <div className="text-xs uppercase tracking-wider text-slate-400">Server Address</div>
              <div className="font-mono-tabular mt-0.5 text-base font-semibold text-emerald-300">{serverIp}</div>
            </div>
            <CopyButton value={serverIp} label="Copy IP" />
          </div>
        </div>

        <ol className="space-y-3 text-xs leading-relaxed text-slate-300">
          <li className="flex items-start gap-2.5">
            <Server className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />
            <span>
              Launch Minecraft Java Edition <strong className="text-white">{version}</strong>, open{' '}
              <strong className="text-white">Multiplayer → Add Server</strong>, and paste{' '}
              <code className="font-mono text-emerald-300">{serverIp}</code>.
            </span>
          </li>
          <li className="flex items-start gap-2.5">
            <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />
            <span>
              Sign in with Discord on this site and run <code className="font-mono text-amber-300">/link</code> in-game
              to synchronize your profile and chat permissions.
            </span>
          </li>
          <li className="flex items-start gap-2.5">
            <Terminal className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />
            <span>
              Need support or announcements?{' '}
              <a
                href={discordInviteUrl}
                target="_blank"
                rel="noreferrer"
                className="font-medium text-emerald-300 underline underline-offset-2 hover:text-emerald-200"
              >
                Join our Discord community
              </a>
              .
            </span>
          </li>
        </ol>

        <div className="flex justify-end pt-2">
          <button
            type="button"
            onClick={onClose}
            className="rounded border border-white/12 bg-white/5 px-4 py-2 text-xs font-semibold text-white hover:bg-white/10"
          >
            Done
          </button>
        </div>
      </div>
    </Modal>
  );
}
