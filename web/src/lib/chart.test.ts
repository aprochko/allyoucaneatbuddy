import { describe, expect, it } from "vitest";
import { addDays, change, movingAverage, niceScale, weekdayOf, weekly, yOf } from "./chart";

describe("niceScale", () => {
  it("rounds the axis up to a nice step", () => {
    expect(niceScale(2380, 3)).toEqual({ max: 3000, step: 1000 });
    expect(niceScale(3212, 4)).toEqual({ max: 4000, step: 1000 });
    expect(niceScale(47, 4)).toEqual({ max: 60, step: 20 });
    expect(niceScale(9, 4)).toEqual({ max: 10, step: 2.5 });
  });
  it("survives an empty chart", () => {
    expect(niceScale(0)).toEqual({ max: 1, step: 1 });
  });
});

describe("yOf", () => {
  it("puts the target line where it belongs and clamps", () => {
    expect(yOf(1500, 3000, 150)).toBe(75);
    expect(yOf(4000, 3000, 150)).toBe(0);
    expect(yOf(-5, 3000, 150)).toBe(150);
  });
});

describe("weekly", () => {
  it("folds 90 days into weeks ending on the last day", () => {
    const days = Array.from({ length: 90 }, (_, i) => ({ date: addDays("2026-09-13", i) }));
    const w = weekly(days);
    expect(w).toHaveLength(13);
    expect(w[w.length - 1].to).toBe("2026-12-11");
    expect(w[w.length - 1].items).toHaveLength(7);
    expect(w[0].items).toHaveLength(6);
  });
});

describe("dates in Russian", () => {
  it("names weekdays", () => {
    expect(weekdayOf("2026-12-11")).toBe("пт");
    expect(weekdayOf("2026-12-14")).toBe("пн");
  });
  it("adds days across months", () => {
    expect(addDays("2026-12-31", 1)).toBe("2027-01-01");
    expect(addDays("2026-03-01", -1)).toBe("2026-02-28");
  });
});

describe("change", () => {
  it("gives percent, or nothing without a base", () => {
    expect(change(108, 100)).toBe(8);
    expect(change(80, 100)).toBe(-20);
    expect(change(10, 0)).toBeNull();
    expect(change(10, null)).toBeNull();
  });
});

describe("movingAverage", () => {
  it("averages the last n points", () => {
    expect(movingAverage([1, 2, 3, 4], 2)).toEqual([1, 1.5, 2.5, 3.5]);
  });
});
