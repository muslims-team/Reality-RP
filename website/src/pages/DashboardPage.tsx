import { CheckCircle2, Clock, Link2, Shield, Unlink, UserCheck } from 'lucide-react';
import { useEffect, useId, useState } from 'react';
import { Link } from 'react-router-dom';
import { Badge } from '../components/ui/Badge';
import { CopyButton } from '../components/ui/CopyButton';
import { Modal } from '../components/ui/Modal';
import { PlayerAvatar } from '../components/ui/PlayerAvatar';
import { useAuth } from '../context/AuthContext';
import { api } from '../lib/api';
import { formatDateTime, formatDuration } from '../lib/format';

export function DashboardPage() {
  const { me, refreshMe } = useAuth();
  const [linkCode, setLinkCode] = useState<{ code: string; expiresAt: string; command: string } | null>(null);
  const [manualCode, setManualCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);
  const [unlinkModalOpen, setUnlinkModalOpen] = useState(false);

  const manualInputId = useId();
  const publicToggleId = useId();
  const discordToggleId = useId();

  useEffect(() => {
    document.title = 'Dashboard | Vespera SMP';
  }, []);

  if (!me) return null;

  const { user, linkedMinecraft } = me;

  const handleGenerateCode = async () => {
    setBusy(true);
    setFeedback(null);
    try {
      const res = await api.initiateLink();
      setLinkCode(res);
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Unable to generate code' });
    } finally {
      setBusy(false);
    }
  };

  const handleVerifyMcCode = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!manualCode.trim()) return;
    setBusy(true);
    setFeedback(null);
    try {
      const res = await api.verifyLinkCode(manualCode.trim());
      setManualCode('');
      setLinkCode(null);
      await refreshMe();
      setFeedback({ type: 'ok', text: `Linked Minecraft account ${res.playerUsername}!` });
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Verification failed' });
    } finally {
      setBusy(false);
    }
  };

  const handleConfirmUnlink = async () => {
    setBusy(true);
    setFeedback(null);
    try {
      await api.unlinkMinecraft();
      setUnlinkModalOpen(false);
      await refreshMe();
      setFeedback({ type: 'ok', text: 'Minecraft account unlinked.' });
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Unlink failed' });
    } finally {
      setBusy(false);
    }
  };

  const handleSettingChange = async (key: 'showProfilePublic' | 'showDiscordOnProfile', value: boolean) => {
    setFeedback(null);
    try {
      await api.updateSettings({ [key]: value });
      await refreshMe();
      setFeedback({ type: 'ok', text: 'Privacy preferences updated.' });
    } catch (err) {
      setFeedback({ type: 'err', text: err instanceof Error ? err.message : 'Failed to save setting' });
    }
  };

  return (
    <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/[0.08] pb-6">
        <div>
          <h1 className="text-3xl font-bold text-white">Account Dashboard</h1>
          <p className="mt-1 text-sm text-slate-400">
            Manage your Discord session, Minecraft account link, and profile privacy.
          </p>
        </div>
        {user.role === 'admin' && (
          <Link
            to="/admin"
            className="inline-flex items-center gap-2 rounded border border-amber-500/40 bg-amber-500/10 px-4 py-2 text-xs font-semibold text-amber-200 hover:bg-amber-500/20"
          >
            <Shield className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Open Admin Dashboard</span>
          </Link>
        )}
      </div>

      {feedback && (
        <div
          role={feedback.type === 'err' ? 'alert' : 'status'}
          className={`mt-6 rounded border px-4 py-3 text-sm ${
            feedback.type === 'err'
              ? 'border-rose-500/30 bg-rose-500/10 text-rose-200'
              : 'border-emerald-500/30 bg-emerald-500/10 text-emerald-200'
          }`}
        >
          {feedback.text}
        </div>
      )}

      <div className="mt-6 grid gap-6 lg:grid-cols-12">
        {/* Connected Discord */}
        <section className="lg:col-span-5">
          <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-6">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold text-white">Connected Discord</h2>
              <Badge tone="emerald">
                <UserCheck className="h-3 w-3" aria-hidden="true" />
                <span>Authenticated</span>
              </Badge>
            </div>

            <div className="mt-5 flex items-center gap-4">
              {user.avatarUrl ? (
                <img
                  src={user.avatarUrl}
                  alt={`${user.discordUsername}'s Discord avatar`}
                  width={56}
                  height={56}
                  className="h-14 w-14 rounded-md border border-white/10"
                />
              ) : (
                <div className="flex h-14 w-14 items-center justify-center rounded-md border border-white/10 bg-slate-800 font-semibold text-slate-200">
                  {user.discordUsername.slice(0, 2).toUpperCase()}
                </div>
              )}
              <div>
                <div className="text-lg font-semibold text-white">
                  {user.discordGlobalName || user.discordUsername}
                </div>
                <div className="text-xs text-slate-400">@{user.discordUsername}</div>
                <div className="font-mono-tabular mt-1 text-[11px] text-slate-500">ID: {user.discordId}</div>
              </div>
            </div>

            {/* Privacy Settings */}
            <div className="mt-6 space-y-3 border-t border-white/[0.08] pt-5">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-400">Privacy Settings</h3>

              <label htmlFor={publicToggleId} className="flex cursor-pointer items-start justify-between gap-3 text-xs">
                <div>
                  <span className="font-medium text-slate-200">Public Leaderboard &amp; Profile</span>
                  <span className="block text-slate-400">Show your Minecraft profile in public rankings.</span>
                </div>
                <input
                  id={publicToggleId}
                  type="checkbox"
                  checked={user.settings.showProfilePublic}
                  onChange={(e) => void handleSettingChange('showProfilePublic', e.target.checked)}
                  className="mt-0.5 h-4 w-4 rounded"
                />
              </label>

              <label
                htmlFor={discordToggleId}
                className="flex cursor-pointer items-start justify-between gap-3 text-xs"
              >
                <div>
                  <span className="font-medium text-slate-200">Display Discord Tag</span>
                  <span className="block text-slate-400">Show your Discord username on your public player page.</span>
                </div>
                <input
                  id={discordToggleId}
                  type="checkbox"
                  checked={user.settings.showDiscordOnProfile}
                  onChange={(e) => void handleSettingChange('showDiscordOnProfile', e.target.checked)}
                  className="mt-0.5 h-4 w-4 rounded"
                />
              </label>
            </div>
          </div>
        </section>

        {/* Minecraft Account Link */}
        <section className="lg:col-span-7">
          <div className="rounded-md border border-white/[0.08] bg-[#0F131C] p-6">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold text-white">Minecraft Account Link</h2>
              <Badge tone={linkedMinecraft ? 'emerald' : 'amber'}>
                {linkedMinecraft ? (
                  <>
                    <CheckCircle2 className="h-3 w-3" aria-hidden="true" />
                    <span>Verified</span>
                  </>
                ) : (
                  <>
                    <Link2 className="h-3 w-3" aria-hidden="true" />
                    <span>Not Linked</span>
                  </>
                )}
              </Badge>
            </div>

            {linkedMinecraft && linkedMinecraft.player ? (
              <div className="mt-5">
                <div className="flex flex-wrap items-center justify-between gap-4 rounded border border-white/10 bg-[#080A0F] p-4">
                  <div className="flex items-center gap-3.5">
                    <PlayerAvatar
                      uuid={linkedMinecraft.player.uuid}
                      username={linkedMinecraft.player.username}
                      size={48}
                    />
                    <div>
                      <Link
                        to={`/players/${encodeURIComponent(linkedMinecraft.player.username)}`}
                        className="text-base font-semibold text-white hover:text-emerald-300"
                      >
                        {linkedMinecraft.player.username}
                      </Link>
                      <div className="font-mono-tabular text-xs text-slate-400">{linkedMinecraft.player.uuid}</div>
                      <div className="mt-0.5 text-[11px] text-slate-500">
                        Verified {formatDateTime(linkedMinecraft.verifiedAt)}
                      </div>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => setUnlinkModalOpen(true)}
                    className="inline-flex items-center gap-1.5 rounded border border-rose-500/30 bg-rose-500/10 px-3 py-1.5 text-xs font-medium text-rose-200 hover:bg-rose-500/20"
                  >
                    <Unlink className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>Unlink</span>
                  </button>
                </div>

                <dl className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
                  <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                    <dt className="text-[11px] text-slate-400">Playtime</dt>
                    <dd className="font-mono-tabular mt-1 text-sm font-semibold text-white">
                      {formatDuration(linkedMinecraft.player.totalPlaytimeSeconds)}
                    </dd>
                  </div>
                  <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                    <dt className="text-[11px] text-slate-400">Rank</dt>
                    <dd className="font-mono-tabular mt-1 text-sm font-semibold text-amber-300">
                      #{linkedMinecraft.leaderboardPosition ?? '—'}
                    </dd>
                  </div>
                  <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                    <dt className="text-[11px] text-slate-400">Kills / Deaths</dt>
                    <dd className="font-mono-tabular mt-1 text-sm font-semibold text-white">
                      {linkedMinecraft.player.kills} / {linkedMinecraft.player.deaths}
                    </dd>
                  </div>
                  <div className="rounded border border-white/[0.06] bg-[#080A0F] p-3">
                    <dt className="text-[11px] text-slate-400">Blocks Mined</dt>
                    <dd className="font-mono-tabular mt-1 text-sm font-semibold text-white">
                      {linkedMinecraft.player.blocksBroken.toLocaleString()}
                    </dd>
                  </div>
                </dl>
              </div>
            ) : (
              <div className="mt-5 space-y-6">
                {/* Option 1: Generate Code -> Run in MC */}
                <div className="rounded border border-white/[0.08] bg-[#080A0F] p-4">
                  <h3 className="text-sm font-semibold text-white">Option 1: Verify In-Game</h3>
                  <p className="mt-1 text-xs text-slate-400">
                    Generate a temporary code and run it in Minecraft chat to prove account ownership.
                  </p>

                  {!linkCode ? (
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => void handleGenerateCode()}
                      className="mt-3 rounded border border-emerald-500/40 bg-emerald-500/15 px-4 py-2 text-xs font-semibold text-emerald-200 hover:bg-emerald-500/25 disabled:opacity-50"
                    >
                      Generate Verification Code
                    </button>
                  ) : (
                    <div className="mt-3 flex flex-wrap items-center justify-between gap-3 rounded border border-emerald-500/30 bg-emerald-500/[0.07] p-3">
                      <div>
                        <div className="font-mono-tabular text-sm font-bold text-emerald-300">{linkCode.command}</div>
                        <div className="mt-0.5 flex items-center gap-1 text-[11px] text-slate-400">
                          <Clock className="h-3 w-3" aria-hidden="true" />
                          <span>Expires {formatDateTime(linkCode.expiresAt)}</span>
                        </div>
                      </div>
                      <CopyButton value={linkCode.command} label="Copy Command" />
                    </div>
                  )}
                </div>

                {/* Option 2: Enter Code from MC */}
                <form onSubmit={(e) => void handleVerifyMcCode(e)} className="rounded border border-white/[0.08] bg-[#080A0F] p-4">
                  <h3 className="text-sm font-semibold text-white">Option 2: Enter In-Game Code</h3>
                  <p className="mt-1 text-xs text-slate-400">
                    Already ran <code className="font-mono text-amber-300">/link</code> inside Minecraft? Paste your{' '}
                    <code className="font-mono">MC-XXXXXX</code> code here.
                  </p>
                  <div className="mt-3 flex flex-col gap-2 sm:flex-row">
                    <label htmlFor={manualInputId} className="sr-only">
                      Minecraft verification code
                    </label>
                    <input
                      id={manualInputId}
                      type="text"
                      value={manualCode}
                      onChange={(e) => setManualCode(e.target.value)}
                      placeholder="MC-XXXXXX"
                      className="font-mono-tabular flex-1 rounded border border-white/12 bg-[#0F131C] px-3 py-2 text-sm uppercase text-white placeholder:text-slate-500"
                    />
                    <button
                      type="submit"
                      disabled={busy || !manualCode.trim()}
                      className="rounded border border-white/12 bg-white/10 px-4 py-2 text-xs font-semibold text-white hover:bg-white/15 disabled:opacity-50"
                    >
                      Verify Code
                    </button>
                  </div>
                </form>
              </div>
            )}
          </div>
        </section>
      </div>

      <Modal open={unlinkModalOpen} onClose={() => setUnlinkModalOpen(false)} title="Unlink Minecraft Account">
        <p className="text-sm text-slate-300">
          Are you sure you want to disconnect{' '}
          <strong className="text-white">{linkedMinecraft?.player?.username}</strong> from your Discord account? You can
          re-link at any time.
        </p>
        <div className="mt-6 flex justify-end gap-2">
          <button
            type="button"
            autoFocus
            onClick={() => setUnlinkModalOpen(false)}
            className="rounded border border-white/12 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-200 hover:bg-white/10"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={() => void handleConfirmUnlink()}
            className="rounded border border-rose-500/40 bg-rose-500/20 px-4 py-2 text-xs font-semibold text-rose-200 hover:bg-rose-500/30 disabled:opacity-50"
          >
            Confirm Unlink
          </button>
        </div>
      </Modal>
    </div>
  );
}
