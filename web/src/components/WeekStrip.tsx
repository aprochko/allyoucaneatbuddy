import { useStats } from "../api/hooks";
import { addDays, weekdayOf } from "../lib/chart";
import { MiniRing } from "./Rings";

/**
 * Seven days with a small kcal ring each, the selected one raised. The week shown is the one that holds the selected
 * day, Monday first; future days are dimmed and not clickable.
 */
export function WeekStrip({ profileId, day, today, onPick }: { profileId: string; day: string; today: string; onPick: (d: string) => void }) {
  const dow = (new Date(day + "T12:00:00").getDay() + 6) % 7;
  const monday = addDays(day, -dow);
  const sunday = addDays(monday, 6);
  const { data } = useStats(profileId, 7, sunday);
  const days = Array.from({ length: 7 }, (_, i) => addDays(monday, i));
  return (
    <div className="flex items-center gap-1">
      <button onClick={() => onPick(addDays(monday, -7))} className="grid h-14 w-6 shrink-0 place-items-center text-ink-3" aria-label="←">
        ‹
      </button>
      <div className="grid flex-1 grid-cols-7 gap-1">
        {days.map((d) => {
          const s = data?.days.find((x) => x.date === d);
          const future = d > today;
          const selected = d === day;
          return (
            <button
              key={d}
              disabled={future}
              onClick={() => onPick(d)}
              className={`press flex flex-col items-center gap-1 rounded-2xl py-1.5 transition ${selected ? "glass" : ""} ${future ? "opacity-35" : ""}`}
              aria-current={selected ? "date" : undefined}
            >
              <span className={`text-[11px] font-bold uppercase ${d === today ? "text-accent" : "text-ink-3"}`}>{weekdayOf(d)}</span>
              <MiniRing value={s?.kcal ?? 0} target={s?.target.kcal ?? 1} color={s && s.kcal > s.target.kcal * 1.1 ? "var(--warn)" : "var(--energy)"} size={26} stroke={4}>
                {s?.kcalHit ? <span className="size-1.5 rounded-full bg-good" /> : null}
              </MiniRing>
              <span className={`text-[13px] leading-4 ${selected ? "font-extrabold" : "font-semibold text-ink-2"}`}>{Number(d.slice(8))}</span>
            </button>
          );
        })}
      </div>
      <button
        onClick={() => onPick(addDays(monday, 7) > today ? today : addDays(monday, 7))}
        disabled={sunday >= today}
        className="grid h-14 w-6 shrink-0 place-items-center text-ink-3 disabled:opacity-0"
        aria-label="→"
      >
        ›
      </button>
    </div>
  );
}
