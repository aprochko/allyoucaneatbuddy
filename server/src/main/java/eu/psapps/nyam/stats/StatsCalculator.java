package eu.psapps.nyam.stats;

import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.stats.StatsView.Avg;
import eu.psapps.nyam.stats.StatsView.Day;
import eu.psapps.nyam.stats.StatsView.Hits;
import eu.psapps.nyam.stats.StatsView.MealStat;
import eu.psapps.nyam.stats.StatsView.Source;
import eu.psapps.nyam.stats.StatsView.Streak;
import eu.psapps.nyam.stats.StatsView.Target;
import eu.psapps.nyam.stats.StatsView.Top;
import eu.psapps.nyam.stats.StatsView.Weight;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/** Builds a {@link StatsView} from per-day sums; no database here, so it is tested on plain data. */
public final class StatsCalculator {

    /** Sums of one logged day. Times are local and null when not known. */
    public record DayRow(LocalDate date, double kcal, double protein, double fat, double carbs, double fiber,
            double sugar, double salt, LocalTime firstAt, LocalTime lastAt, double kcalAfter21) {}

    public record MealRow(LocalDate date, String meal, double kcal, double protein, double fiber, double sugar,
            LocalTime firstAt) {}

    public record ItemRow(String name, double kcal, double sugar, double fiber, double protein) {}

    /** A day's targets and the goal in force. */
    public record DayTarget(Target target, Goal goal) {}

    public record Input(LocalDate from, LocalDate to, LocalDate today, List<DayRow> days, List<DayRow> prevDays,
            List<MealRow> meals, List<ItemRow> items, Map<LocalDate, Integer> water, List<Weight> weights,
            NavigableSet<LocalDate> loggedDates, Function<LocalDate, DayTarget> targets,
            Map<String, String> mealNames, List<String> mealOrder, Double targetWeightKg, boolean weightHidden) {}

    private StatsCalculator() {}

    public static StatsView compute(Input in) {
        Map<LocalDate, DayRow> byDate = new LinkedHashMap<>();
        in.days().forEach(d -> byDate.put(d.date(), d));
        List<Day> days = new ArrayList<>();
        for (LocalDate d = in.from(); !d.isAfter(in.to()); d = d.plusDays(1)) {
            days.add(day(d, byDate.get(d), in.water().getOrDefault(d, 0), in.targets().apply(d)));
        }
        List<Day> full = days.stream().filter(Day::full).toList();
        Hits hits = new Hits((int) full.stream().filter(Day::kcalHit).count(),
                (int) full.stream().filter(d -> d.protein() >= d.target().protein() * 0.9).count(),
                (int) full.stream().filter(d -> d.fiber() >= d.target().fiber() * 0.9).count(),
                (int) full.stream().filter(d -> d.sugar() > d.target().sugarMax()).count(),
                (int) full.stream().filter(d -> d.salt() > d.target().saltMax()).count());

        // The window before, as long as this one, for "up 8%".
        List<Day> prev = new ArrayList<>();
        Map<LocalDate, DayRow> prevByDate = new LinkedHashMap<>();
        in.prevDays().forEach(d -> prevByDate.put(d.date(), d));
        long len = in.to().toEpochDay() - in.from().toEpochDay() + 1;
        for (LocalDate d = in.from().minusDays(len); d.isBefore(in.from()); d = d.plusDays(1)) {
            prev.add(day(d, prevByDate.get(d), in.water().getOrDefault(d, 0), in.targets().apply(d)));
        }
        List<Day> prevFull = prev.stream().filter(Day::full).toList();

        DayTarget last = in.targets().apply(in.to());
        return new StatsView(in.from(), in.to(), days, (int) days.stream().filter(Day::logged).count(), full.size(),
                avg(full.isEmpty() ? days : full, full.isEmpty()), hits,
                streak(in.loggedDates(), in.to().isAfter(in.today()) ? in.today() : in.to(), in.today()),
                meals(in, full), top(in.items()), in.weightHidden(), in.weightHidden() ? List.of() : in.weights(),
                in.targetWeightKg(), last.goal(), prevFull.isEmpty() ? null : avg(prevFull, false), prevFull.size());
    }

    static Day day(LocalDate date, DayRow r, int water, DayTarget t) {
        Target target = t.target();
        if (r == null) {
            return new Day(date, false, false, 0, 0, 0, 0, 0, 0, 0, water, target, null, null, 0, false);
        }
        boolean full = r.kcal() >= target.kcal() * 0.5;
        return new Day(date, true, full, r1(r.kcal()), r1(r.protein()), r1(r.fat()), r1(r.carbs()), r1(r.fiber()),
                r1(r.sugar()), r2(r.salt()), water, target, hhmm(r.firstAt()), hhmm(r.lastAt()),
                r1(r.kcalAfter21()), kcalHit(r.kcal(), target.kcal(), t.goal()));
    }

    /** In the corridor of the day's goal: ±10% to keep, -15..+5% to lose, -5..+15% to gain. */
    public static boolean kcalHit(double kcal, int target, Goal goal) {
        if (target <= 0) {
            return false;
        }
        double k = kcal / target;
        return switch (goal == null ? Goal.MAINTAIN : goal) {
            case LOSE -> k >= 0.85 && k <= 1.05;
            case GAIN -> k >= 0.95 && k <= 1.15;
            default -> k >= 0.9 && k <= 1.1;
        };
    }

    /** {@code allDays}: no full day, so the targets alone are meaningful, the averages are zero. */
    static Avg avg(List<Day> days, boolean targetsOnly) {
        if (days.isEmpty()) {
            return new Avg(0, 0, 0, 0, 0, 0, 0, 0, new Target(0, 0, 0, 0, 0, 0, 0, 0));
        }
        Target t = new Target((int) Math.round(mean(days, d -> d.target().kcal())),
                r1(mean(days, d -> d.target().protein())), r1(mean(days, d -> d.target().fat())),
                r1(mean(days, d -> d.target().carbs())), r1(mean(days, d -> d.target().fiber())),
                r1(mean(days, d -> d.target().sugarMax())), r2(mean(days, d -> d.target().saltMax())),
                (int) Math.round(mean(days, d -> d.target().waterMl())));
        if (targetsOnly) {
            return new Avg(0, 0, 0, 0, 0, 0, 0, (int) Math.round(mean(days, Day::waterMl)), t);
        }
        return new Avg(r1(mean(days, Day::kcal)), r1(mean(days, Day::protein)), r1(mean(days, Day::fat)),
                r1(mean(days, Day::carbs)), r1(mean(days, Day::fiber)), r1(mean(days, Day::sugar)),
                r2(mean(days, Day::salt)), (int) Math.round(mean(days, Day::waterMl)), t);
    }

    /**
     * Consecutive logged days ending on {@code asOf}; when {@code asOf} is today and nothing is logged yet, ending
     * yesterday: an empty today does not break it.
     */
    public static Streak streak(NavigableSet<LocalDate> logged, LocalDate asOf, LocalDate today) {
        boolean todayLogged = logged.contains(asOf);
        LocalDate end = todayLogged || !asOf.equals(today) ? asOf : asOf.minusDays(1);
        int current = 0;
        for (LocalDate d = end; logged.contains(d); d = d.minusDays(1)) {
            current++;
        }
        int best = 0;
        int run = 0;
        LocalDate prev = null;
        for (LocalDate d : logged) {
            if (d.isAfter(asOf)) {
                break;
            }
            run = prev != null && prev.plusDays(1).equals(d) ? run + 1 : 1;
            best = Math.max(best, run);
            prev = d;
        }
        return new Streak(current, Math.max(best, current), todayLogged);
    }

    static List<MealStat> meals(Input in, List<Day> full) {
        var fullDates = full.stream().map(Day::date).collect(java.util.stream.Collectors.toSet());
        double total = full.stream().mapToDouble(Day::kcal).sum();
        Map<String, List<MealRow>> byMeal = new LinkedHashMap<>();
        in.mealOrder().forEach(k -> byMeal.put(k, new ArrayList<>()));
        in.meals().stream().filter(m -> fullDates.contains(m.date()))
                .forEach(m -> byMeal.computeIfAbsent(m.meal(), k -> new ArrayList<>()).add(m));
        List<MealStat> out = new ArrayList<>();
        byMeal.forEach((key, rows) -> {
            if (rows.isEmpty() && !in.mealOrder().contains(key)) {
                return;
            }
            int n = rows.size();
            List<LocalTime> times = rows.stream().map(MealRow::firstAt).filter(java.util.Objects::nonNull).toList();
            String avgTime = times.isEmpty() ? null : hhmm(LocalTime.ofSecondOfDay(
                    Math.round(times.stream().mapToInt(LocalTime::toSecondOfDay).average().orElse(0))));
            out.add(new MealStat(key, in.mealNames().get(key), n, n == 0 ? 0 : r1(sum(rows, MealRow::kcal) / n),
                    n == 0 ? 0 : r1(sum(rows, MealRow::protein) / n), n == 0 ? 0 : r1(sum(rows, MealRow::fiber) / n),
                    n == 0 ? 0 : r1(sum(rows, MealRow::sugar) / n),
                    total == 0 ? 0 : Math.round(sum(rows, MealRow::kcal) / total * 1000) / 1000.0, avgTime));
        });
        return out;
    }

    static Top top(List<ItemRow> items) {
        return new Top(top(items, ItemRow::kcal), top(items, ItemRow::sugar), top(items, ItemRow::fiber),
                top(items, ItemRow::protein));
    }

    private static List<Source> top(List<ItemRow> items, ToDoubleFunction<ItemRow> f) {
        double total = items.stream().mapToDouble(f).sum();
        if (total <= 0) {
            return List.of();
        }
        return items.stream().filter(i -> f.applyAsDouble(i) > 0)
                .sorted(Comparator.comparingDouble(f).reversed()).limit(5)
                .map(i -> new Source(i.name(), r1(f.applyAsDouble(i)),
                        Math.round(f.applyAsDouble(i) / total * 1000) / 1000.0))
                .toList();
    }

    private static <T> double mean(Collection<T> xs, ToDoubleFunction<T> f) {
        return xs.stream().mapToDouble(f).average().orElse(0);
    }

    private static <T> double sum(Collection<T> xs, ToDoubleFunction<T> f) {
        return xs.stream().mapToDouble(f).sum();
    }

    static String hhmm(LocalTime t) {
        return t == null ? null : String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    static double r1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
