import { describe, expect, it } from "vitest";
import { addDays, calendar, change, dayState, movingAverage, niceScale, weekdayOf, weekly, yOf } from "./chart";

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

describe("calendar", () => {
  const d = (date: string, o: Partial<{ logged: boolean; full: boolean; kcalHit: boolean; kcal: number }> = {}) => ({
    date,
    logged: true,
    full: true,
    kcalHit: false,
    kcal: 2000,
    target: { kcal: 2000 },
    ...o,
  });

  it("tells a day's state", () => {
    const today = "2026-12-12";
    expect(dayState(d("2026-12-10", { kcalHit: true }), today)).toBe("hit");
    expect(dayState(d("2026-12-10", { kcal: 2600 }), today)).toBe("over");
    expect(dayState(d("2026-12-10", { kcal: 1400 }), today)).toBe("under");
    expect(dayState(d("2026-12-10", { full: false }), today)).toBe("partial");
    expect(dayState(d("2026-12-10", { logged: false, full: false }), today)).toBe("empty");
    expect(dayState(d("2026-12-13"), today)).toBe("future");
  });

  it("lays days out in weeks from Monday", () => {
    // 2026-12-02 is a Wednesday, 2026-12-08 a Tuesday.
    const days = ["02", "03", "04", "05", "06", "07", "08"].map((x) => d(`2026-12-${x}`, { kcalHit: true }));
    const weeks = calendar(days, "2026-12-12");
    expect(weeks).toHaveLength(2);
    expect(weeks[0].slice(0, 2)).toEqual([null, null]);
    expect(weeks[0][2]).toEqual({ date: "2026-12-02", day: 2, state: "hit" });
    expect(weeks[1][0]?.date).toBe("2026-12-07");
    expect(weeks[1].slice(2)).toEqual([null, null, null, null, null]);
  });

  it("fills gaps in the stats as empty days", () => {
    const weeks = calendar([d("2026-12-07"), d("2026-12-09")], "2026-12-12");
    expect(weeks[0][1]).toEqual({ date: "2026-12-08", day: 8, state: "empty" });
  });
});
