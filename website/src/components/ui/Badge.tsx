import type { ReactNode } from 'react';

type BadgeTone = 'emerald' | 'amber' | 'rose' | 'slate' | 'sky';

const TONE_CLASSES: Record<BadgeTone, string> = {
  emerald: 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300',
  amber: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  rose: 'border-rose-500/30 bg-rose-500/10 text-rose-300',
  slate: 'border-white/10 bg-white/5 text-slate-300',
  sky: 'border-sky-500/30 bg-sky-500/10 text-sky-300',
};

export function Badge({
  tone = 'slate',
  children,
  className = '',
}: {
  tone?: BadgeTone;
  children: ReactNode;
  className?: string;
}) {
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded border px-2 py-0.5 text-xs font-medium tracking-tight ${TONE_CLASSES[tone]} ${className}`}
    >
      {children}
    </span>
  );
}
