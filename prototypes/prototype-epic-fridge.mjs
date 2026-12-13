// Prototype of the fridge (epic «Холодильник»), outside the app. Run: node --test prototypes/prototype-epic-fridge.mjs
// What it checks: a photo of a shelf turned into proposed changes against the stored list (the photo sees only part
// of the fridge, so nothing disappears without a tick), applying the ticked changes, taking a cooked dish's
// ingredients off the list (grams against pieces, once per dish), and what spoils soon.
// What it does NOT prove: how well the AI recognises products and guesses shelf life, the screens.
// Key decision found here: the AI names the fridge item it means by id (it gets the list with ids), so writing off
// does not depend on matching "куриное филе" against "курица" by text. Text matching stays only as a fallback.
import { test } from "node:test";
import assert from "node:assert/strict";

export const SOON_DAYS = 2;
const EPS = 0.05;

export const key = (name) =>
  name.toLowerCase().replace(/ё/g, "е").replace(/\(.*?\)/g, "").replace(/\s+/g, " ").trim();

const addDays = (iso, n) => {
  const d = new Date(iso + "T00:00:00Z");
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
};
const days = (from, to) => Math.round((Date.parse(to) - Date.parse(from)) / 86400000);

/** Grams of an item's quantity; null when unknown ("есть" without amount). */
export function gramsOf(item) {
  if (item.qty == null) return null;
  return item.unit === "pcs" ? item.qty * (item.gramsPerUnit ?? 100) : item.qty;
}

/**
 * What the AI saw on a photo → proposed changes. `seen` items carry `fridgeId` when the AI recognised a stored item,
 * otherwise a fallback by name key. Stored items not seen are proposed for removal, unticked: the photo shows a shelf,
 * not the whole fridge.
 */
export function diff(fridge, seen, today) {
  const byId = new Map(fridge.map((i) => [i.id, i]));
  const byKey = new Map(fridge.map((i) => [key(i.name), i]));
  const matched = new Set();
  const changes = [];
  for (const s of seen) {
    const old = (s.fridgeId && byId.get(s.fridgeId)) || byKey.get(key(s.name));
    const expires = s.expiresInDays != null ? addDays(today, s.expiresInDays) : null;
    if (!old || matched.has(old.id)) {
      changes.push({ kind: "ADD", name: s.name, qty: s.qty, unit: s.unit, gramsPerUnit: s.gramsPerUnit ?? null, expires, approx: true, tick: true });
      continue;
    }
    matched.add(old.id);
    const sameQty = old.qty === s.qty || (old.qty != null && s.qty != null && Math.abs(old.qty - s.qty) <= Math.max(EPS, 0.1 * old.qty));
    if (sameQty && old.unit === s.unit) continue;
    // more than before: something was bought, the new part spoils later, the old part first — keep the earlier date
    const more = old.qty != null && s.qty != null && s.qty > old.qty;
    changes.push({
      kind: "UPDATE", id: old.id, name: old.name, from: old.qty, qty: s.qty, unit: s.unit,
      expires: more ? old.expires ?? expires : old.expires, tick: true,
    });
  }
  for (const i of fridge) if (!matched.has(i.id)) changes.push({ kind: "GONE", id: i.id, name: i.name, tick: false });
  return changes;
}

let seq = 100;
/** The list after the ticked changes. */
export function apply(fridge, changes) {
  let out = fridge.map((i) => ({ ...i }));
  for (const c of changes.filter((c) => c.tick)) {
    if (c.kind === "ADD") out.push({ id: `f${seq++}`, name: c.name, qty: c.qty, unit: c.unit, gramsPerUnit: c.gramsPerUnit, expires: c.expires, approx: c.approx });
    if (c.kind === "UPDATE") out = out.map((i) => (i.id === c.id ? { ...i, qty: c.qty, unit: c.unit, expires: c.expires } : i));
    if (c.kind === "GONE") out = out.filter((i) => i.id !== c.id);
  }
  return out;
}

/**
 * A dish was cooked: its fridge ingredients come off the list, once per dish. Pieces are taken in whole halves
 * (half an onion is real, 0.37 eggs is not). An item with unknown amount stays: we can't tell it ran out.
 * Returns the new list and the names that ran out.
 */
export function cook(fridge, ingredients) {
  const out = fridge.map((i) => ({ ...i }));
  const gone = [];
  for (const ing of ingredients) {
    const item = (ing.fridgeId && out.find((i) => i.id === ing.fridgeId)) || out.find((i) => key(i.name) === key(ing.name));
    if (!item || item.qty == null) continue;
    const take = item.unit === "pcs" ? Math.ceil((ing.grams / (item.gramsPerUnit ?? 100)) * 2 - EPS) / 2 : ing.grams;
    item.qty = Math.round((item.qty - take) * 10) / 10;
    if (item.qty <= EPS) {
      gone.push(item.name);
      out.splice(out.indexOf(item), 1);
    }
  }
  return { fridge: out, gone };
}

/** Spoils within SOON_DAYS (or already spoiled), soonest first. */
export function soon(fridge, today) {
  return fridge
    .filter((i) => i.expires && days(today, i.expires) <= SOON_DAYS)
    .map((i) => ({ name: i.name, left: days(today, i.expires) }))
    .sort((a, b) => a.left - b.left);
}

// ── tests ────────────────────────────────────────────────────────────────────

const TODAY = "2026-12-13";
const fridge0 = () => [
  { id: "f1", name: "Куриное филе", qty: 600, unit: "g", expires: "2026-12-14", approx: true },
  { id: "f2", name: "Яйца", qty: 6, unit: "pcs", gramsPerUnit: 60, expires: "2026-12-25", approx: true },
  { id: "f3", name: "Молоко", qty: 1000, unit: "ml", expires: "2026-12-16", approx: false },
  { id: "f4", name: "Кабачок", qty: 2, unit: "pcs", gramsPerUnit: 300, expires: "2026-12-18", approx: true },
  { id: "f5", name: "Горчица", qty: null, unit: "g", expires: null },
];

test("photo of one shelf: new product added, changed amount updated, unseen items only offered for removal", () => {
  const seen = [
    { fridgeId: "f2", name: "яйца", qty: 4, unit: "pcs", gramsPerUnit: 60 },
    { name: "Творог 5%", qty: 400, unit: "g", gramsPerUnit: null, expiresInDays: 5 },
    { fridgeId: "f3", name: "молоко", qty: 1000, unit: "ml" },
  ];
  const ch = diff(fridge0(), seen, TODAY);
  assert.deepEqual(ch.filter((c) => c.kind !== "GONE").map((c) => [c.kind, c.name, c.qty]), [
    ["UPDATE", "Яйца", 4],
    ["ADD", "Творог 5%", 400],
  ]);
  assert.equal(ch.find((c) => c.kind === "ADD").expires, "2026-12-18");
  const gone = ch.filter((c) => c.kind === "GONE");
  assert.deepEqual(gone.map((c) => c.name), ["Куриное филе", "Кабачок", "Горчица"]);
  assert.ok(gone.every((c) => !c.tick), "nothing is removed unless ticked");
  const after = apply(fridge0(), ch);
  assert.equal(after.length, 6);
  assert.equal(after.find((i) => i.id === "f2").qty, 4);
});

test("same amount within 10% is not a change; without fridgeId the name still matches", () => {
  const ch = diff(fridge0(), [{ name: "КУРИНОЕ ФИЛЕ", qty: 580, unit: "g" }], TODAY);
  assert.equal(ch.filter((c) => c.kind !== "GONE").length, 0);
});

test("more than before: something was bought, the earlier date stays", () => {
  const ch = diff(fridge0(), [{ fridgeId: "f1", name: "курица", qty: 1600, unit: "g", expiresInDays: 3 }], TODAY);
  const u = ch.find((c) => c.kind === "UPDATE");
  assert.equal(u.qty, 1600);
  assert.equal(u.expires, "2026-12-14");
});

test("the AI naming one stored item twice adds the second as a new product, not a double update", () => {
  const ch = diff(fridge0(), [
    { fridgeId: "f4", name: "кабачок", qty: 1, unit: "pcs", gramsPerUnit: 300 },
    { fridgeId: "f4", name: "баклажан", qty: 1, unit: "pcs", gramsPerUnit: 250 },
  ], TODAY);
  assert.deepEqual(ch.filter((c) => c.kind !== "GONE").map((c) => c.kind), ["UPDATE", "ADD"]);
});

test("ticked removal removes", () => {
  const ch = diff(fridge0(), [], TODAY).map((c) => (c.name === "Горчица" ? { ...c, tick: true } : c));
  assert.ok(!apply(fridge0(), ch).some((i) => i.name === "Горчица"));
});

test("cooking: grams come off grams, pieces off pieces in halves, what ran out is reported", () => {
  const { fridge, gone } = cook(fridge0(), [
    { fridgeId: "f1", name: "куриное филе", grams: 600 },
    { fridgeId: "f2", name: "яйца", grams: 130 }, // 2.17 eggs → 2.5
    { fridgeId: "f4", name: "кабачок", grams: 300 },
    { name: "Молоко", grams: 200 }, // no id: by name
    { name: "соль", grams: 5 }, // not in the fridge: nothing happens
  ]);
  assert.deepEqual(gone, ["Куриное филе"]);
  assert.equal(fridge.find((i) => i.id === "f2").qty, 3.5);
  assert.equal(fridge.find((i) => i.id === "f4").qty, 1);
  assert.equal(fridge.find((i) => i.id === "f3").qty, 800);
});

test("cooking more than there is empties the item, never negative; unknown amount stays", () => {
  const { fridge, gone } = cook(fridge0(), [
    { fridgeId: "f3", name: "молоко", grams: 1500 },
    { fridgeId: "f5", name: "горчица", grams: 10 },
  ]);
  assert.deepEqual(gone, ["Молоко"]);
  assert.ok(fridge.some((i) => i.id === "f5"));
});

test("soon: spoiled and within two days, soonest first; no date never counts", () => {
  const f = [...fridge0(), { id: "f9", name: "Сметана", qty: 200, unit: "g", expires: "2026-12-12" }];
  assert.deepEqual(soon(f, TODAY), [
    { name: "Сметана", left: -1 },
    { name: "Куриное филе", left: 1 },
  ]);
  assert.deepEqual(soon(f, "2026-12-16").map((s) => s.name), ["Сметана", "Куриное филе", "Молоко", "Кабачок"]);
});

test("grams of an item: pieces by weight of one, unknown stays unknown", () => {
  const [f1, f2, , , f5] = fridge0();
  assert.equal(gramsOf(f1), 600);
  assert.equal(gramsOf(f2), 360);
  assert.equal(gramsOf(f5), null);
});
