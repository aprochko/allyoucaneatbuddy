import type { Food } from "../api/types";

export interface Part {
  food: Pick<Food, "kcal" | "protein" | "fat" | "carbs">;
  grams: number;
}

export interface DishTotals {
  /** The weight the values spread over: cooked when given, else the raw sum. */
  weight: number;
  per100: { kcal: number; protein: number; fat: number; carbs: number };
  total: { kcal: number; protein: number; fat: number; carbs: number };
}

/** The server's DishCalculator for the editor's live preview: the same sums, before saving. */
export function dishTotals(parts: Part[], cookedGrams?: number | null): DishTotals {
  const raw = parts.reduce((a, p) => a + p.grams, 0);
  const weight = cookedGrams && cookedGrams > 0 ? cookedGrams : raw;
  const sum = (k: keyof Part["food"]) => parts.reduce((a, p) => a + (p.food[k] * p.grams) / 100, 0);
  const total = { kcal: sum("kcal"), protein: sum("protein"), fat: sum("fat"), carbs: sum("carbs") };
  const f = weight > 0 ? 100 / weight : 0;
  return {
    weight,
    total,
    per100: { kcal: total.kcal * f, protein: total.protein * f, fat: total.fat * f, carbs: total.carbs * f },
  };
}
