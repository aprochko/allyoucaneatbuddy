package eu.psapps.nyam.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.stats.StatsCalculator.DayRow;
import eu.psapps.nyam.stats.StatsCalculator.DayTarget;
import eu.psapps.nyam.stats.StatsCalculator.ItemRow;
import eu.psapps.nyam.stats.StatsCalculator.MealRow;
import eu.psapps.nyam.stats.StatsView.Target;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class StatsCalculatorTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
    static final Target T = new Target(2000, 80, 70, 250, 30, 50, 6, 2000);

    static DayRow row(LocalDate d, double kcal) {
        return new DayRow(d, kcal, 60, 60, 200, 20, 40, 5, LocalTime.of(8, 0), LocalTime.of(20, 0), 0);
    }

    static StatsCalculator.Input input(List<DayRow> days, List<DayRow> prev, Function<LocalDate, DayTarget> t,
            List<MealRow> meals, TreeSet<LocalDate> logged) {
        return new StatsCalculator.Input(TODAY.minusDays(6), TODAY, TODAY, days, prev, meals,
                List.of(new ItemRow("Шоколад", 500, 50, 1, 5), new ItemRow("Яблоко", 100, 20, 4, 1)), Map.of(),
                List.of(), logged, t, Map.of("c1", "Полдник"), List.of("BREAKFAST", "c1"), null, false);
    }

    @Test
    void averagesCountOnlyFullDays() {
        List<DayRow> days = List.of(row(TODAY.minusDays(6), 2000), row(TODAY.minusDays(5), 1800),
                row(TODAY.minusDays(3), 500), row(TODAY, 2400));
        var s = StatsCalculator.compute(input(days, List.of(), d -> new DayTarget(T, Goal.MAINTAIN), List.of(),
                new TreeSet<>(days.stream().map(DayRow::date).toList())));
        assertEquals(7, s.days().size());
        assertEquals(4, s.loggedDays());
        assertEquals(3, s.fullDays());
        assertFalse(s.days().get(3).full(), "500 of 2000 kcal is a gap in logging");
        assertEquals(2066.7, s.avg().kcal());
        assertEquals(2, s.hit().kcal(), "2000 and 1800 are within ±10%, 2400 is not");
        assertNull(s.prev());
        assertEquals("Шоколад", s.top().sugar().get(0).name());
        assertEquals(0.714, s.top().sugar().get(0).share());
    }

    @Test
    void goalChangesTheCorridor() {
        assertTrue(StatsCalculator.kcalHit(1720, 2000, Goal.LOSE));
        assertFalse(StatsCalculator.kcalHit(1720, 2000, Goal.MAINTAIN));
        assertTrue(StatsCalculator.kcalHit(2280, 2000, Goal.GAIN));
        assertFalse(StatsCalculator.kcalHit(2280, 2000, Goal.LOSE));
    }

    @Test
    void targetsFollowThePeriodOfEachDay() {
        LocalDate switchDay = TODAY.minusDays(2);
        Target lower = new Target(1600, 80, 60, 200, 30, 40, 6, 2000);
        List<DayRow> days = List.of(row(TODAY.minusDays(4), 2000), row(TODAY.minusDays(1), 1600));
        var s = StatsCalculator.compute(input(days, List.of(),
                d -> d.isBefore(switchDay) ? new DayTarget(T, Goal.MAINTAIN) : new DayTarget(lower, Goal.LOSE),
                List.of(), new TreeSet<>()));
        assertEquals(2000, s.days().get(2).target().kcal());
        assertEquals(1600, s.days().get(5).target().kcal());
        assertEquals(2, s.hit().kcal());
        assertEquals(Goal.LOSE, s.goal());
    }

    @Test
    void emptyTodayDoesNotBreakTheStreak() {
        var logged = new TreeSet<LocalDate>();
        for (int i = 1; i <= 5; i++) {
            logged.add(TODAY.minusDays(i));
        }
        logged.add(TODAY.minusDays(10));
        logged.add(TODAY.minusDays(11));
        var s = StatsCalculator.streak(logged, TODAY, TODAY);
        assertEquals(5, s.current());
        assertEquals(5, s.best());
        assertFalse(s.today());

        logged.add(TODAY);
        assertEquals(6, StatsCalculator.streak(logged, TODAY, TODAY).current());

        // A past day with nothing logged has no streak.
        assertEquals(0, StatsCalculator.streak(logged, TODAY.minusDays(6), TODAY).current());
        assertEquals(2, StatsCalculator.streak(logged, TODAY.minusDays(6), TODAY).best());
    }

    @Test
    void mealsShareAndTime() {
        List<DayRow> days = new ArrayList<>();
        List<MealRow> meals = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            LocalDate d = TODAY.minusDays(i);
            days.add(row(d, 2000));
            meals.add(new MealRow(d, "BREAKFAST", 500, 10, 3, 10, LocalTime.of(8, i * 10)));
            meals.add(new MealRow(d, "c1", 300, 5, 1, 20, null));
        }
        var s = StatsCalculator.compute(input(days, List.of(), d -> new DayTarget(T, Goal.MAINTAIN), meals,
                new TreeSet<>()));
        var b = s.meals().get(0);
        assertEquals("BREAKFAST", b.key());
        assertEquals(4, b.days());
        assertEquals(500, b.avgKcal());
        assertEquals(0.25, b.share());
        assertEquals("08:15", b.avgTime());
        var c = s.meals().get(1);
        assertEquals("Полдник", c.name());
        assertNull(c.avgTime());
    }

    @Test
    void previousWindowForTheTrend() {
        List<DayRow> prev = new ArrayList<>();
        for (int i = 7; i < 14; i++) {
            prev.add(row(TODAY.minusDays(i), 2200));
        }
        var s = StatsCalculator.compute(input(List.of(row(TODAY, 2000)), prev, d -> new DayTarget(T, Goal.MAINTAIN),
                List.of(), new TreeSet<>()));
        assertEquals(7, s.prevFullDays());
        assertEquals(2200, s.prev().kcal());
    }
}
