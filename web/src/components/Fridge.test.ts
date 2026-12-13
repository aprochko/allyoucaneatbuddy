import { describe, expect, it } from "vitest";
import { amount, expiry } from "./Fridge";
import { eatenText } from "../pages/Plan";

describe("fridge labels", () => {
  it("amounts by unit, unknown amount is «есть»", () => {
    expect(amount(600, "g")).toBe("600 г");
    expect(amount(3.5, "pcs")).toBe("3,5 шт.");
    expect(amount(null, "ml")).toBe("есть");
  });

  it("dates: spoiled, today, tomorrow, the day after, then a date", () => {
    expect(expiry("2026-12-12", -1)).toBe("просрочено");
    expect(expiry("2026-12-13", 0)).toBe("до сегодня");
    expect(expiry("2026-12-14", 1)).toBe("до завтра");
    expect(expiry("2026-12-15", 2)).toBe("до послезавтра");
    expect(expiry("2026-12-25", 12)).toMatch(/^до 25 дек/);
    expect(expiry(null, null)).toBeNull();
  });

  it("eaten toast names what ran out", () => {
    expect(eatenText(["Молоко", "Яйца"])).toBe("Записано в дневник. Закончилось: Молоко, Яйца");
    expect(eatenText([])).toBe("Записано в дневник");
  });
});
