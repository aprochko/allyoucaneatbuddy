import { describe, expect, it } from "vitest";
import { dishTotals } from "./dish";

const buckwheat = { kcal: 308, protein: 12.6, fat: 3.3, carbs: 57.1 };
const butter = { kcal: 748, protein: 0.5, fat: 82.5, carbs: 0.8 };

describe("dishTotals", () => {
  it("spreads the raw sum over the raw weight", () => {
    const d = dishTotals([
      { food: buckwheat, grams: 100 },
      { food: butter, grams: 10 },
    ]);
    expect(d.weight).toBe(110);
    expect(d.total.kcal).toBeCloseTo(382.8);
    expect(d.per100.kcal).toBeCloseTo(348, 0);
  });

  it("uses the cooked weight when given", () => {
    const d = dishTotals([{ food: buckwheat, grams: 100 }], 300);
    expect(d.weight).toBe(300);
    expect(d.per100.kcal).toBeCloseTo(102.67, 1);
    expect(d.total.kcal).toBeCloseTo(308);
  });

  it("is all zeros for an empty dish", () => {
    expect(dishTotals([]).per100.kcal).toBe(0);
  });
});
