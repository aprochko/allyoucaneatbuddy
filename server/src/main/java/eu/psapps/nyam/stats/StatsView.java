package eu.psapps.nyam.stats;

import eu.psapps.nyam.nutrition.Goal;
import java.time.LocalDate;
import java.util.List;

/**
 * A profile's intake over a window of days. Averages and hits count only full days (at least half the day's kcal
 * logged): a half-logged day is a gap in logging, not a fast.
 */
public record StatsView(
        LocalDate from,
        LocalDate to,
        List<Day> days,
        int loggedDays,
        int fullDays,
        Avg avg,
        Hits hit,
        Streak streak,
        List<MealStat> meals,
        Top top,
        boolean weightHidden,
        List<Weight> weights,
        Double targetWeightKg,
        Goal goal,
        Avg prev,
        int prevFullDays) {

    /** Targets of one day: from the goal period in force that day. */
    public record Target(int kcal, double protein, double fat, double carbs, double fiber, double sugarMax,
            double saltMax, int waterMl) {}

    /** {@code firstAt}, {@code lastAt}: local "HH:mm" of entries logged on their own day; null otherwise. */
    public record Day(LocalDate date, boolean logged, boolean full, double kcal, double protein, double fat,
            double carbs, double fiber, double sugar, double salt, int waterMl, Target target, String firstAt,
            String lastAt, double kcalAfter21, boolean kcalHit) {}

    public record Avg(double kcal, double protein, double fat, double carbs, double fiber, double sugar, double salt,
            int waterMl, Target target) {}

    /** How many full days met each target. */
    public record Hits(int kcal, int protein, int fiber, int sugarOver, int saltOver) {}

    public record Streak(int current, int best, boolean today) {}

    /** {@code share}: of all kcal in full days; {@code avgTime}: "HH:mm" or null. */
    public record MealStat(String key, String name, int days, double avgKcal, double avgProtein, double avgFiber,
            double avgSugar, double share, String avgTime) {}

    public record Source(String name, double amount, double share) {}

    public record Top(List<Source> kcal, List<Source> sugar, List<Source> fiber, List<Source> protein) {}

    public record Weight(LocalDate date, double kg) {}
}
