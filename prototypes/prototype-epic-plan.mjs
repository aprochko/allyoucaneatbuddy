// Prototype of the meal planner's arithmetic (epic «План»), outside the app. Run: node --test prototypes/
// What it checks: portions of one shared dish for people with different targets, "cook now" against what is left of
// today, a day of the plan against each person's corridor, the shopping list minus what is at home.
// What it does NOT prove: the quality of the AI's dishes, the photo of the fridge, the screens.
import { test } from "node:test";
import assert from "node:assert/strict";

/** Share of the day's energy per meal: the four standard ones; own meals split what is left evenly. */
export const DEFAULT_SHARE = { BREAKFAST: 0.25, LUNCH: 0.35, DINNER: 0.3, SNACK: 0.1 };

export function mealShares(keys) {
  const known = keys.filter((k) => k in DEFAULT_SHARE);
  const own = keys.filter((k) => !(k in DEFAULT_SHARE));
  const s = {};
  let sum = 0;
  for (const k of known) sum += s[k] = DEFAULT_SHARE[k];
  const rest = Math.max(0.1 * own.length, 1 - sum);
  for (const k of own) s[k] = rest / own.length;
  const total = Object.values(s).reduce((a, b) => a + b, 0);
  for (const k of keys) s[k] = s[k] / total;
  return s;
}

const MIN_G = 80;
const MAX_G = 700;
const round10 = (g) => Math.round(g / 10) * 10;

/** Grams of a dish (kcal per 100 g) that give `kcal`; null: this person should not have it now. */
export function gramsFor(kcal100, kcal) {
  if (kcal100 <= 0) return MIN_G;
  const g = (kcal / kcal100) * 100;
  if (g < MIN_G * 0.6) return null;
  return Math.min(MAX_G, Math.max(MIN_G, round10(g)));
}

/** A planned meal: each eater's portion by their own target and the meal's share of their day. */
export function portions(dish, eaters, slot) {
  return eaters.map((p) => {
    const share = mealShares(p.slots)[slot] ?? 0.25;
    return { name: p.name, grams: gramsFor(dish.kcal100, p.targets.kcal * share) };
  });
}

/**
 * "Cook now": what is left of today for this meal, keeping the later meals' shares in reserve. Eaten energy counts,
 * so a big lunch makes a smaller dinner.
 */
export function leftForNow(p, slot) {
  const shares = mealShares(p.slots);
  const order = p.slots;
  const later = order.slice(order.indexOf(slot) + 1).reduce((a, k) => a + shares[k], 0);
  const left = p.targets.kcal - p.eatenKcal - p.targets.kcal * later;
  return Math.max(0, left);
}

export function portionsNow(dish, eaters, slot) {
  return eaters.map((p) => ({ name: p.name, grams: gramsFor(dish.kcal100, leftForNow(p, slot)) }));
}

/** A planned day for one person: within ±10 % of the target is ok, as on «Сегодня». */
export function dayCheck(target, meals) {
  const kcal = meals.reduce((a, m) => a + (m.kcal100 * m.grams) / 100, 0);
  const protein = meals.reduce((a, m) => a + (m.protein100 * m.grams) / 100, 0);
  const ratio = kcal / target.kcal;
  return {
    kcal: Math.round(kcal),
    status: ratio < 0.9 ? "low" : ratio > 1.1 ? "high" : "ok",
    proteinOk: protein >= target.proteinG * 0.9,
  };
}

/** Lower case, ё → е, no brackets or extra spaces: «Куриное филе (охл.)» and «куриное  филе» are one thing. */
export function key(name) {
  return name.toLowerCase().replace(/ё/g, "е").replace(/\(.*?\)/g, "").replace(/\s+/g, " ").trim();
}

/**
 * The shopping list: every planned dish scales its ingredients to the grams the eaters get, summed by name; what is at
 * home is taken off (an amount when the photo gave one, else the whole line); rounded up to 50 g.
 */
export function shopping(planned, home) {
  const need = new Map();
  for (const m of planned) {
    const total = m.dish.ingredients.reduce((a, i) => a + i.grams, 0);
    const eaten = m.portions.reduce((a, p) => a + (p.grams ?? 0), 0);
    const f = eaten / total;
    for (const i of m.dish.ingredients) {
      const k = key(i.name);
      const prev = need.get(k) ?? { name: i.name, grams: 0 };
      prev.grams += i.grams * f;
      need.set(k, prev);
    }
  }
  for (const h of home) {
    const k = key(h.name);
    if (!need.has(k)) continue;
    if (h.grams == null) need.delete(k);
    else {
      const left = need.get(k).grams - h.grams;
      if (left <= 0) need.delete(k);
      else need.get(k).grams = left;
    }
  }
  return [...need.values()].filter((x) => x.grams > 0).map((x) => ({ name: x.name, grams: Math.ceil(x.grams / 50) * 50 }));
}

// --- the family of the tests -----------------------------------------------------------------------------------
const STD = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];
const mom = { name: "Мама (ГВ)", targets: { kcal: 2360, proteinG: 77 }, slots: STD, eatenKcal: 0 };
const dad = { name: "Папа", targets: { kcal: 2600, proteinG: 90 }, slots: STD, eatenKcal: 0 };
const teen = { name: "Маша, 14", targets: { kcal: 1860, proteinG: 54 }, slots: ["BREAKFAST", "school", "LUNCH", "DINNER"], eatenKcal: 0 };
const pasta = {
  name: "Паста с курицей и брокколи",
  kcal100: 150,
  protein100: 11,
  ingredients: [
    { name: "Макароны сухие", grams: 300 },
    { name: "Куриное филе", grams: 400 },
    { name: "Брокколи", grams: 300 },
    { name: "Сливки 10%", grams: 200 },
  ],
};

test("shares add up to one, own meals included", () => {
  const s = mealShares(teen.slots);
  assert.ok(Math.abs(Object.values(s).reduce((a, b) => a + b, 0) - 1) < 1e-9);
  assert.ok(s.school > 0 && s.school < s.LUNCH);
});

test("one dish, three portions by each one's targets", () => {
  const out = portions(pasta, [mom, dad, teen], "DINNER");
  const g = Object.fromEntries(out.map((p) => [p.name, p.grams]));
  assert.ok(g["Папа"] > g["Мама (ГВ)"] && g["Мама (ГВ)"] > g["Маша, 14"], JSON.stringify(g));
  assert.equal(g["Папа"], 520); // 2600 × 0.30 / 150 × 100
  for (const p of out) assert.equal(p.grams % 10, 0);
});

test("cook now: a big day so far makes a small dinner, a full day none", () => {
  const ate = { ...dad, eatenKcal: 1900 };
  const [p] = portionsNow(pasta, [ate], "DINNER");
  assert.ok(p.grams < 520 && p.grams >= 80, String(p.grams));
  const full = { ...dad, eatenKcal: 2600 };
  assert.equal(portionsNow(pasta, [full], "DINNER")[0].grams, null);
});

test("cook now keeps the later meals in reserve", () => {
  const morning = portionsNow(pasta, [dad], "BREAKFAST")[0].grams;
  assert.equal(morning, round10((2600 * 0.25) / 150 * 100));
});

test("portions stay sane for very light and very dense dishes", () => {
  assert.equal(gramsFor(30, 900), 700); // soup: at most 700 g
  assert.equal(gramsFor(600, 300), 80); // nuts: at least 80 g
});

test("a planned day is checked against the ±10 % corridor", () => {
  const day = [
    { kcal100: 150, protein100: 11, grams: 470 },
    { kcal100: 120, protein100: 8, grams: 600 },
    { kcal100: 350, protein100: 12, grams: 150 },
    { kcal100: 100, protein100: 3, grams: 350 },
  ];
  const c = dayCheck(mom.targets, day);
  assert.equal(c.status, "ok", JSON.stringify(c));
  assert.equal(dayCheck(mom.targets, day.slice(0, 1)).status, "low");
});

test("shopping: scaled to the portions, summed by name, minus what is at home", () => {
  const dinner = { dish: pasta, portions: portions(pasta, [mom, dad, teen], "DINNER") };
  const list = shopping([dinner, dinner], [
    { name: "макароны сухие", grams: null }, // a pack on the photo, amount unknown: enough
    { name: "Куриное  филе (охл.)", grams: 300 },
  ]);
  const names = list.map((x) => x.name);
  assert.ok(!names.includes("Макароны сухие"));
  const chicken = list.find((x) => x.name === "Куриное филе");
  // portions 470 + 520 + 370 = 1360 g of a 1200 g pot → ×1.133 × 400 g × 2 = 907, minus 300 at home = 607 → 650
  assert.equal(chicken.grams, 650);
  for (const x of list) assert.equal(x.grams % 50, 0);
});

test("a person who should not eat now adds nothing to the list", () => {
  const full = { ...dad, eatenKcal: 2600 };
  const m = { dish: pasta, portions: portionsNow(pasta, [full], "DINNER") };
  assert.deepEqual(shopping([m], []), []);
});
