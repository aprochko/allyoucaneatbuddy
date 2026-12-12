/** Small helpers for the hand-made SVG charts (no chart library). */

/** A "nice" axis maximum and step for values up to {@code max}: 0, step, 2·step … ≥ max, with about {@code ticks} steps. */
export function niceScale(max: number, ticks = 4): { max: number; step: number } {
  if (!(max > 0)) return { max: 1, step: 1 };
  const raw = max / ticks;
  const mag = 10 ** Math.floor(Math.log10(raw));
  const norm = raw / mag;
  const step = (norm <= 1 ? 1 : norm <= 2 ? 2 : norm <= 2.5 ? 2.5 : norm <= 5 ? 5 : 10) * mag;
  return { max: Math.ceil(max / step) * step, step };
}

/** y of a value in a chart of height {@code h} with the axis 0..max (0 at the bottom). */
export function yOf(value: number, max: number, h: number): number {
  return h - (Math.max(0, Math.min(value, max)) / max) * h;
}

export interface Bucket<T> {
  from: string;
  to: string;
  items: T[];
}

/** Groups consecutive days into weeks (for the 90-day chart): seven days each, the last one ending on the last day. */
export function weekly<T extends { date: string }>(days: T[]): Bucket<T>[] {
  const out: Bucket<T>[] = [];
  for (let end = days.length; end > 0; end -= 7) {
    const items = days.slice(Math.max(0, end - 7), end);
    out.unshift({ from: items[0].date, to: items[items.length - 1].date, items });
  }
  return out;
}

const weekdayShort = new Intl.DateTimeFormat("ru", { weekday: "short" });
const dayMonth = new Intl.DateTimeFormat("ru", { day: "numeric", month: "short" });

/** "пн", "вт" … for a "YYYY-MM-DD". */
export function weekdayOf(iso: string): string {
  return weekdayShort.format(new Date(iso + "T12:00:00")).replace(".", "");
}

/** "3 дек." */
export function dayMonthOf(iso: string): string {
  return dayMonth.format(new Date(iso + "T12:00:00"));
}

/** Relative change in percent, or null when there is nothing to compare with. */
export function change(now: number, before: number | null | undefined): number | null {
  if (before == null || !(before > 0)) return null;
  return Math.round(((now - before) / before) * 100);
}

/** Moving average over the last {@code n} points (by index). */
export function movingAverage(values: number[], n: number): number[] {
  return values.map((_, i) => {
    const w = values.slice(Math.max(0, i - n + 1), i + 1);
    return w.reduce((a, b) => a + b, 0) / w.length;
  });
}

/** The ISO day {@code n} days from {@code iso}. */
export function addDays(iso: string, n: number): string {
  const d = new Date(iso + "T12:00:00");
  d.setDate(d.getDate() + n);
  const p = (x: number) => String(x).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

export type DayState = "hit" | "over" | "under" | "partial" | "empty" | "future";

export interface CalendarCell {
  date: string;
  day: number;
  state: DayState;
}

/** How a day went: in the kcal corridor, above or below it (full days only), a start, or nothing. */
export function dayState(d: { date: string; logged: boolean; full: boolean; kcalHit: boolean; kcal: number; target: { kcal: number } }, today: string): DayState {
  if (d.date > today) return "future";
  if (!d.logged) return "empty";
  if (!d.full) return "partial";
  if (d.kcalHit) return "hit";
  return d.kcal > d.target.kcal ? "over" : "under";
}

/**
 * The days as a calendar: weeks from Monday, null where a week reaches outside the range. Days the stats don't cover
 * inside the range count as empty.
 */
export function calendar<T extends Parameters<typeof dayState>[0]>(days: T[], today: string): (CalendarCell | null)[][] {
  if (!days.length) return [];
  const by = new Map(days.map((d) => [d.date, d]));
  const from = days[0].date;
  const to = days[days.length - 1].date;
  const dow = (iso: string) => (new Date(iso + "T12:00:00").getDay() + 6) % 7;
  const weeks: (CalendarCell | null)[][] = [];
  let week: (CalendarCell | null)[] = Array(dow(from)).fill(null);
  for (let d = from; d <= to; d = addDays(d, 1)) {
    const s = by.get(d);
    week.push({ date: d, day: Number(d.slice(8)), state: s ? dayState(s, today) : d > today ? "future" : "empty" });
    if (week.length === 7) {
      weeks.push(week);
      week = [];
    }
  }
  if (week.length) weeks.push([...week, ...Array(7 - week.length).fill(null)]);
  return weeks;
}
