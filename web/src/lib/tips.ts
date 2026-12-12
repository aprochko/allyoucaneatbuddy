import type { Tip } from "../api/types";
import { t } from "../i18n";
import { ru, type MessageKey } from "../i18n/ru";
import type { IconName } from "../components/Icon";

const has = (k: string): k is MessageKey => k in ru;

/** The wording of a tip: its variant, else the nearest one (habits → teen → self, parent → self). */
export function tipText(tip: Tip): { title: string; text: string } | null {
  // Written by Claude on the server for this day: its own words.
  if (tip.key === "ai") return tip.params.title && tip.params.text ? { title: String(tip.params.title), text: String(tip.params.text) } : null;
  const order = tip.variant === "habits" ? ["habits", "teen", "self"] : tip.variant === "self" ? ["self"] : [tip.variant, "self"];
  const key = order.map((v) => `tip.${tip.key}.${v}`).find(has);
  const title = `tip.${tip.key}.title`;
  if (!key || !has(title)) return null;
  const params = Object.fromEntries(Object.entries(tip.params).map(([k, v]) => [k, typeof v === "number" ? Number.isInteger(v) ? v : String(v).replace(".", ",") : v]));
  const text = t(key, params);
  // A text still holding a placeholder lacks a number it needs (e.g. a habits view): leave the tip out.
  if (/\{\w+\}/.test(text)) return null;
  return { title: t(title), text };
}

/** Icon and color of a tip: praise is green, care is amber, a nudge takes the color of what it is about. */
export function tipLook(tip: Tip): { icon: IconName; color: string } {
  if (tip.tone === "POSITIVE") return { icon: tip.key === "streak" ? "flame" : "trophy", color: tip.key === "streak" ? "var(--energy)" : "var(--good)" };
  if (tip.key === "ai" && tip.tone !== "CARE") return { icon: "sparkle", color: "var(--accent)" };
  if (tip.key === "start_day") return { icon: "camera", color: "var(--accent)" };
  if (tip.tone === "CARE") return { icon: "alert", color: "var(--warn)" };
  const k = tip.key;
  if (k.startsWith("protein")) return { icon: "bulb", color: "var(--protein)" };
  if (k.startsWith("fiber")) return { icon: "bulb", color: "var(--fiber)" };
  if (k.startsWith("sugar")) return { icon: "bulb", color: "var(--sugar)" };
  if (k.startsWith("water")) return { icon: "drop", color: "var(--water)" };
  if (k === "late_dinner") return { icon: "moon", color: "var(--protein)" };
  if (k === "weight_trend") return { icon: "trend", color: "var(--carbs)" };
  return { icon: "bulb", color: "var(--accent)" };
}

const KEY = "nyam.tips.hidden";

function hidden(): Record<string, number> {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? "{}") as Record<string, number>;
  } catch {
    return {};
  }
}

/** What "Понятно" hides: the advice itself (a new one comes in a few hours), else the kind of tip. */
function hideKey(profileId: string, tip: Tip): string {
  return tip.key === "ai" ? `${profileId}:ai:${tip.params.text}` : `${profileId}:${tip.key}`;
}

/** "Понятно": not shown again for 7 days, per profile (the hourly advice: that one advice, for a day). */
export function dismissTip(profileId: string, tip: Tip) {
  const h = hidden();
  const now = Date.now();
  for (const [k, until] of Object.entries(h)) if (until < now) delete h[k];
  h[hideKey(profileId, tip)] = now + (tip.key === "ai" ? 1 : 7) * 86_400_000;
  try {
    localStorage.setItem(KEY, JSON.stringify(h));
  } catch {
    /* private mode */
  }
}

export function visibleTips(profileId: string, tips: Tip[]): Tip[] {
  const h = hidden();
  const now = Date.now();
  return tips.filter((tip) => !((h[hideKey(profileId, tip)] ?? 0) > now) && tipText(tip) !== null);
}

/** One tip for Today: the most urgent of the day, else of the week. */
export function tipOfDay(tips: Tip[]): Tip | undefined {
  return tips.find((x) => x.scope === "DAY") ?? tips[0];
}

/** A food the tip suggests, with grams, that one tap can add. */
export function tipFood(tip: Tip): { foodId: string; food: string; grams: number; meal?: string } | null {
  const { foodId, food, grams, meal } = tip.params;
  if (typeof foodId !== "string" || typeof grams !== "number" || !food) return null;
  return { foodId, food: String(food), grams: Math.round(grams), meal: typeof meal === "string" ? meal : undefined };
}
