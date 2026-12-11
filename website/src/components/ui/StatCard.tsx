import type { ReactNode } from 'react';

export function StatCard({
  label,
  value,
  subtext,
  icon,
}: {
  label: string;
  value: string | number;
  subtext?: string;
  icon?: ReactNode;
}) {
  return (
    <div className="surface-card rounded-md border border-white/[0.08] bg-[#0F131C] p-4 transition-colors hover:border-white/[0.14]">
      <div className="flex items-center justify-between gap-2">
        <span className="text-xs font-medium uppercase tracking-wider text-slate-400">{label}</span>
        {icon && <span className="text-slate-400">{icon}</span>}
      </div>
      <div className="font-mono-tabular mt-2 text-2xl font-semibold text-white">{value}</div>
      {subtext && <p className="mt-1 text-xs text-slate-400">{subtext}</p>}
    </div>
  );
}
