import { int, t } from "../i18n";

export function MacroBar({ label, value, target, color, unit }: { label: string; value: number; target: number; color: string; unit?: string }) {
  const frac = target > 0 ? Math.min(value / target, 1) : 0;
  return (
    <div>
      <div className="mb-1 flex items-baseline justify-between text-sm">
        <span className="font-semibold">{label}</span>
        <span className="text-muted tabular-nums">
          {int(value)} / {int(target)} {unit ?? t("n.g")}
        </span>
      </div>
      <div className="h-2.5 overflow-hidden rounded-full" style={{ background: `color-mix(in srgb, ${color} 15%, transparent)` }}>
        <div className="h-full rounded-full transition-[width] duration-700" style={{ width: `${frac * 100}%`, background: color }} />
      </div>
    </div>
  );
}
