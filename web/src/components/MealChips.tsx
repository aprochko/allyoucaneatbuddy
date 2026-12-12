import type { MealSlot } from "../api/types";
import { mealName } from "../lib/meals";

/** The meals of the profile's day to choose from. */
export function MealChips({ slots, value, onChange, nowrap }: { slots: MealSlot[]; value: string | undefined; onChange: (key: string) => void; nowrap?: boolean }) {
  return (
    <div className={`flex gap-2 ${nowrap ? "w-max" : "flex-wrap"}`}>
      {slots.map((s) => (
        <button
          key={s.key}
          type="button"
          onClick={() => onChange(s.key)}
          className={`shrink-0 rounded-full px-4 py-2 text-sm font-semibold ${s.key === value ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}
        >
          {mealName(s)}
        </button>
      ))}
    </div>
  );
}
