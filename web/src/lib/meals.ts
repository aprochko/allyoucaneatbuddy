import type { MealSlot } from "../api/types";
import { t } from "../i18n";
import type { MessageKey } from "../i18n/ru";

const STANDARD = new Set(["BREAKFAST", "LUNCH", "DINNER", "SNACK"]);

/** The name to show: the person's own, else the standard one for the key. */
export function mealName(slot: MealSlot | undefined, key?: string): string {
  if (slot?.name) return slot.name;
  const k = slot?.key ?? key ?? "";
  return STANDARD.has(k) ? t(`meal.${k}` as MessageKey) : t("meal.other");
}

/** "HH:MM" of a slot's time, or "". */
export function hhmm(time: string | null | undefined): string {
  return time ? time.slice(0, 5) : "";
}

/** The meal new food goes to by default: the one with the latest start time not after now (or the last one). */
export function guessMeal(slots: MealSlot[], now = new Date()): string | undefined {
  const minutes = now.getHours() * 60 + now.getMinutes();
  const timed = slots
    .filter((s) => s.startsAt)
    .map((s) => ({ key: s.key, m: Number(s.startsAt!.slice(0, 2)) * 60 + Number(s.startsAt!.slice(3, 5)) }))
    .sort((a, b) => a.m - b.m);
  if (timed.length === 0) return slots[0]?.key;
  const before = timed.filter((s) => s.m <= minutes);
  return (before.length ? before[before.length - 1] : timed[timed.length - 1]).key;
}

/** The icon and tone of a meal (docs/design.md 2.7): by its key, or by words in its own name. */
export function mealLook(slot: MealSlot | undefined): { icon: import("../components/Icon").IconName; color: string } {
  const name = (slot?.name ?? "").toLowerCase();
  const key = slot?.key ?? "";
  if (/школ|сад|работ/.test(name)) return { icon: "backpack", color: "#2D7BE0" };
  if (/полдник|фрукт/.test(name)) return { icon: "apple", color: "#3FA34D" };
  if (key === "BREAKFAST" || /завтрак/.test(name)) return { icon: "sunrise", color: "#E8890C" };
  if (key === "LUNCH" || /обед/.test(name)) return { icon: "sun", color: "#F0700F" };
  if (key === "DINNER" || /ужин/.test(name)) return { icon: "moon", color: "#5B5BD6" };
  if (key === "SNACK" || /перекус/.test(name)) return { icon: "cookie", color: "#D6409F" };
  return { icon: "utensils", color: "var(--ink-2)" };
}
