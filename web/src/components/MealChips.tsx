import type { MealSlot } from "../api/types";
import { mealName } from "../lib/meals";

/** The meals of the profile's day to choose from. */
export function MealChips({ slots, value, onChange }: { slots: MealSlot[]; value: string | undefined; onChange: (key: string) => void }) {
  return (
    <div className="flex flex-wrap gap-2">
      {slots.map((s) => (
        <button
          key={s.key}
          type="button"
          onClick={() => onChange(s.key)}
          className={`rounded-full px-4 py-2 text-sm font-semibold ${s.key === value ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}
        >
          {mealName(s)}
        </button>
      ))}
    </div>
  );
}
