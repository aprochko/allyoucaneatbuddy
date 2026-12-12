import { describe, expect, it } from "vitest";
import type { Tip } from "../api/types";
import { ru } from "../i18n/ru";
import { tipOfDay, tipText } from "./tips";

/** Every key the server's TipEngine can send (keep in sync with tips/TipEngine.java). */
const SERVER_KEYS = [
  "streak", "protein_left", "fiber_left", "log_more", "fiber_good", "fiber_low", "protein_good", "protein_breakfast",
  "breakfast_skipped", "sugar_over", "sugar_better", "salt_over", "late_dinner", "kcal_low", "kcal_over", "kcal_good",
  "weight_trend", "water_low",
];

const tip = (key: string, variant: Tip["variant"], params: Tip["params"], scope: Tip["scope"] = "WEEK"): Tip => ({ key, variant, params, scope, tone: "NUDGE", priority: 1 });

describe("tip texts", () => {
  it("has a title and a self wording for every server key", () => {
    for (const k of SERVER_KEYS) {
      expect(ru, k).toHaveProperty(`tip.${k}.title`);
      expect(ru, k).toHaveProperty(`tip.${k}.self`);
    }
  });

  it("fills numbers and plurals", () => {
    expect(tipText(tip("fiber_low", "self", { avg: 14, target: 30 }))?.text).toContain("14 г из 30");
    expect(tipText(tip("streak", "teen", { n: 3 }))?.text).toBe("3 дня подряд! Так держать.");
    expect(tipText(tip("late_dinner", "self", { k: 5 }))?.text).toContain("5 раз за неделю");
    expect(tipText(tip("salt_over", "self", { avg: 7.4, max: 6 }))?.text).toContain("7,4 г");
  });

  it("speaks about the child to a parent", () => {
    expect(tipText(tip("kcal_low", "parent", { name: "Маша", avg: 1500, target: 1900, k: 4 }))?.text).toMatch(/^Маша ест меньше/);
  });

  it("never shows a number placeholder in the habits view", () => {
    for (const k of SERVER_KEYS) {
      const text = tipText(tip(k, "habits", { k: 4, n: 6, top1: "Шоколад", top2: "Сок", name: "Маша" }));
      if (text) expect(text.text, k).not.toMatch(/\{\w+\}/);
    }
    // An adult-only wording without a habits or teen variant is left out rather than shown broken.
    expect(tipText(tip("weight_trend", "habits", {}))).toBeNull();
  });

  it("prefers a day tip for Today", () => {
    const week = tip("fiber_low", "self", {});
    const day = tip("protein_left", "self", {}, "DAY");
    expect(tipOfDay([week, day])).toBe(day);
    expect(tipOfDay([week])).toBe(week);
  });
});
