import { describe, expect, it } from "vitest";
import type { StatDay } from "../api/types";
import { reviewFullDays } from "./ReviewCard";

const day = (date: string, full: boolean) => ({ date, full }) as StatDay;

describe("reviewFullDays", () => {
  it("counts full days of the seven before today, not today itself", () => {
    const days = [
      day("2026-12-04", true), // eight days ago: outside
      day("2026-12-05", true),
      day("2026-12-06", false),
      day("2026-12-07", true),
      day("2026-12-11", true),
      day("2026-12-12", true), // today: outside
    ];
    expect(reviewFullDays(days, "2026-12-12")).toBe(3);
  });
});
