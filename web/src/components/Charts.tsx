import { useState } from "react";
import type { StatDay, Weight } from "../api/types";
import { int, num, t } from "../i18n";
import { dayMonthOf, movingAverage, niceScale, weekdayOf, weekly, yOf } from "../lib/chart";

const H = 150;

interface Bar {
  key: string;
  label: string;
  value: number;
  target: number;
  logged: boolean;
  full: boolean;
  hit: boolean;
  today?: boolean;
  title: string;
}

/**
 * Daily energy against the target: a bar per day (per week for long windows), the target as a dashed line with a
 * ±10 % band. A bar in the corridor is energy-colored, above it amber, below it pale; an unlogged day is a dot.
 */
export function EnergyBars({ days, today, onPick }: { days: StatDay[]; today: string; onPick?: (day: string) => void }) {
  const [active, setActive] = useState<string | null>(null);
  const weeks = days.length > 35;
  const bars: Bar[] = weeks
    ? weekly(days).map((w) => {
        const full = w.items.filter((d) => d.full);
        const value = full.length ? full.reduce((a, d) => a + d.kcal, 0) / full.length : 0;
        const target = w.items.reduce((a, d) => a + d.target.kcal, 0) / w.items.length;
        return {
          key: w.from,
          label: dayMonthOf(w.from),
          value,
          target,
          logged: full.length > 0,
          full: full.length > 0,
          hit: full.length > 0 && Math.abs(value - target) <= target * 0.1,
          title: `${dayMonthOf(w.from)} – ${dayMonthOf(w.to)}`,
        };
      })
    : days.map((d) => ({
        key: d.date,
        label: days.length <= 7 ? weekdayOf(d.date) : String(Number(d.date.slice(8))),
        value: d.kcal,
        target: d.target.kcal,
        logged: d.logged,
        full: d.full,
        hit: d.kcalHit,
        today: d.date === today,
        title: dayMonthOf(d.date),
      }));
  const top = Math.max(...bars.map((b) => Math.max(b.value, b.target * 1.1)), 1);
  const scale = niceScale(top, 3);
  const n = bars.length;
  const W = 320;
  const slot = W / n;
  const bw = Math.min(28, slot * 0.62);
  const target = bars.reduce((a, b) => a + b.target, 0) / n;
  const sel = bars.find((b) => b.key === active);
  const labelEvery = n > 20 ? 5 : 1;
  return (
    <div className="relative">
      <svg viewBox={`0 0 ${W} ${H + 22}`} className="w-full overflow-visible" role="img" aria-label={t("stats.avgPerDay")}>
        {[1, 2, 3].map((i) => (
          <line key={i} x1={0} x2={W} y1={yOf(scale.step * i, scale.max, H)} y2={yOf(scale.step * i, scale.max, H)} stroke="var(--line)" />
        ))}
        <rect x={0} width={W} y={yOf(target * 1.1, scale.max, H)} height={yOf(target * 0.9, scale.max, H) - yOf(target * 1.1, scale.max, H)} fill="var(--good)" opacity={0.1} />
        <line x1={0} x2={W} y1={yOf(target, scale.max, H)} y2={yOf(target, scale.max, H)} stroke="var(--ink-3)" strokeDasharray="4 4" />
        {bars.map((b, i) => {
          const x = i * slot + (slot - bw) / 2;
          const y = yOf(b.value, scale.max, H);
          const over = b.full && b.value > b.target * 1.1;
          const color = !b.full ? "var(--ink-3)" : over ? "var(--warn)" : "var(--energy)";
          return (
            <g key={b.key} onClick={() => (onPick && !weeks ? onPick(b.key) : setActive(active === b.key ? null : b.key))} onMouseEnter={() => setActive(b.key)} onMouseLeave={() => setActive(null)} className="cursor-pointer">
              <rect x={i * slot} y={0} width={slot} height={H} fill="transparent" />
              {b.logged ? (
                <rect
                  className="grow"
                  style={{ animationDelay: `${i * 25}ms` }}
                  x={x}
                  y={y}
                  width={bw}
                  height={Math.max(H - y, 2)}
                  rx={Math.min(7, bw / 2)}
                  fill={color}
                  opacity={b.full && !b.hit && !over ? 0.55 : active && active !== b.key ? 0.45 : 1}
                />
              ) : (
                <circle cx={x + bw / 2} cy={H - 2} r={2} fill="var(--ink-3)" />
              )}
              {i % labelEvery === 0 && (
                <text x={x + bw / 2} y={H + 16} textAnchor="middle" fontSize={10.5} fontWeight={b.today ? 800 : 600} fill={b.today ? "var(--ink)" : "var(--ink-3)"}>
                  {b.label}
                </text>
              )}
            </g>
          );
        })}
        <text x={W} y={yOf(target, scale.max, H) - 4} textAnchor="end" fontSize={10} fontWeight={700} fill="var(--ink-3)">
          {t("stats.target")} {int(target)}
        </text>
      </svg>
      {sel && (
        <div className="float pointer-events-none absolute left-1/2 top-0 -translate-x-1/2 rounded-xl px-3 py-1.5 text-xs font-bold whitespace-nowrap">
          {sel.title}: {sel.logged ? `${int(sel.value)} ${t("n.kcal")}` : "—"}
        </div>
      )}
    </div>
  );
}

/** Weight: measurements as dots, the line through them, a softer 7-point moving average, the goal as a dashed line. */
export function WeightLine({ weights, goal }: { weights: Weight[]; goal: number | null }) {
  if (weights.length === 0) return null;
  const W = 320;
  const vals = weights.map((w) => w.kg);
  const lo = Math.min(...vals, goal ?? Infinity) - 0.5;
  const hi = Math.max(...vals, goal ?? -Infinity) + 0.5;
  const t0 = new Date(weights[0].date).getTime();
  const t1 = new Date(weights[weights.length - 1].date).getTime();
  const x = (d: string) => (t1 === t0 ? W / 2 : ((new Date(d).getTime() - t0) / (t1 - t0)) * (W - 16) + 8);
  const y = (v: number) => 8 + ((hi - v) / (hi - lo)) * (H - 16);
  const path = (ps: number[]) => ps.map((v, i) => `${i ? "L" : "M"}${x(weights[i].date).toFixed(1)} ${y(v).toFixed(1)}`).join(" ");
  const avg = movingAverage(vals, 7);
  return (
    <svg viewBox={`0 0 ${W} ${H + 20}`} className="w-full overflow-visible" role="img" aria-label={t("stats.weight")}>
      {goal != null && (
        <>
          <line x1={0} x2={W} y1={y(goal)} y2={y(goal)} stroke="var(--good)" strokeDasharray="4 4" />
          <text x={W} y={y(goal) - 4} textAnchor="end" fontSize={10} fontWeight={700} fill="var(--good)">
            {t("stats.goalWeight", { kg: num(goal) })}
          </text>
        </>
      )}
      {weights.length > 2 && <path d={path(avg)} fill="none" stroke="var(--carbs)" strokeOpacity={0.35} strokeWidth={6} strokeLinecap="round" strokeLinejoin="round" />}
      <path d={path(vals)} fill="none" stroke="var(--carbs)" strokeWidth={2.5} strokeLinecap="round" strokeLinejoin="round" />
      {weights.map((w) => (
        <circle key={w.date} cx={x(w.date)} cy={y(w.kg)} r={3.5} fill="var(--surface)" stroke="var(--carbs)" strokeWidth={2} />
      ))}
      <text x={x(weights[0].date)} y={H + 16} fontSize={10.5} fontWeight={600} fill="var(--ink-3)">
        {dayMonthOf(weights[0].date)}
      </text>
      {weights.length > 1 && (
        <text x={x(weights[weights.length - 1].date)} y={H + 16} textAnchor="end" fontSize={10.5} fontWeight={600} fill="var(--ink-3)">
          {dayMonthOf(weights[weights.length - 1].date)}
        </text>
      )}
    </svg>
  );
}

export function Sparkline({ values, color, width = 120, height = 30 }: { values: number[]; color: string; width?: number; height?: number }) {
  if (values.length < 2) return null;
  const lo = Math.min(...values);
  const hi = Math.max(...values);
  const d = values
    .map((v, i) => `${i ? "L" : "M"}${((i / (values.length - 1)) * (width - 4) + 2).toFixed(1)} ${(hi === lo ? height / 2 : 2 + ((hi - v) / (hi - lo)) * (height - 4)).toFixed(1)}`)
    .join(" ");
  return (
    <svg width={width} height={height} className="overflow-visible">
      <path d={d} fill="none" stroke={color} strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

/** A thin horizontal bar of shares, e.g. kcal by meal or the protein/fat/carbs split. */
export function StackBar({ parts }: { parts: { value: number; color: string; label: string }[] }) {
  const sum = parts.reduce((a, p) => a + p.value, 0) || 1;
  return (
    <div className="flex h-3 w-full gap-0.5 overflow-hidden rounded-full">
      {parts.map((p) => (
        <span key={p.label} title={p.label} className="h-full first:rounded-l-full last:rounded-r-full" style={{ width: `${(p.value / sum) * 100}%`, background: p.color, transition: "width .9s cubic-bezier(.2,.8,.2,1)" }} />
      ))}
    </div>
  );
}
