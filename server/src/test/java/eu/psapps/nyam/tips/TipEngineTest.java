package eu.psapps.nyam.tips;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.psapps.nyam.nutrition.Focus;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.stats.StatsCalculator;
import eu.psapps.nyam.stats.StatsCalculator.DayRow;
import eu.psapps.nyam.stats.StatsCalculator.DayTarget;
import eu.psapps.nyam.stats.StatsCalculator.ItemRow;
import eu.psapps.nyam.stats.StatsCalculator.MealRow;
import eu.psapps.nyam.stats.StatsView;
import eu.psapps.nyam.stats.StatsView.Target;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class TipEngineTest {

    static final LocalDate DAY = LocalDate.of(2026, 12, 11);
    static final Target T = new Target(2000, 80, 70, 250, 30, 50, 6, 2000);

    /** A week of {@code n} full days like {@code r} (dates filled in), with breakfast rows. */
    static StatsView week(int n, DayRow r, double breakfastProtein, List<ItemRow> items, Goal goal) {
        List<DayRow> days = new ArrayList<>();
        List<MealRow> meals = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            LocalDate d = DAY.minusDays(i);
            days.add(new DayRow(d, r.kcal(), r.protein(), r.fat(), r.carbs(), r.fiber(), r.sugar(), r.salt(),
                    r.firstAt(), r.lastAt(), r.kcalAfter21()));
            meals.add(new MealRow(d, "BREAKFAST", 400, breakfastProtein, 2, 5, LocalTime.of(8, 0)));
        }
        return StatsCalculator.compute(new StatsCalculator.Input(DAY.minusDays(7), DAY.minusDays(1), DAY, days,
                List.of(), meals, items, Map.of(), List.of(), new TreeSet<>(), d -> new DayTarget(T, goal), Map.of(),
                List.of("BREAKFAST", "LUNCH", "DINNER"), null, false));
    }

    static DayRow r(double kcal, double protein, double fiber, double sugar, double salt) {
        return new DayRow(DAY, kcal, protein, 70, 250, fiber, sugar, salt, LocalTime.of(8, 0), LocalTime.of(20, 0), 0);
    }

    static StatsView.Day today(double kcal, double protein) {
        return new StatsView.Day(DAY, true, kcal >= 1000, kcal, protein, 50, 200, 20, 20, 3, 0, T, "08:00", "18:00",
                0, false);
    }

    static TipEngine.Context ctx(StatsView week, StatsView.Day today, LocalTime now, int age, boolean parent,
            Goal goal) {
        return new TipEngine.Context(week, today, now, 7, true, age, parent, false, "Маша", goal, Set.of(), null,
                List.of(), true, false, List.of());
    }

    static List<String> keys(List<TipEngine.Tip> tips) {
        return tips.stream().map(TipEngine.Tip::key).toList();
    }

    @Test
    void fiberLowAndItsThreshold() {
        var low = TipEngine.tips(ctx(week(5, r(2000, 85, 20, 20, 4), 20, List.of(), Goal.MAINTAIN), null, null, 35,
                false, Goal.MAINTAIN));
        assertTrue(keys(low).contains("fiber_low"));
        var tip = low.stream().filter(t -> t.key().equals("fiber_low")).findFirst().orElseThrow();
        assertEquals(20L, tip.params().get("avg"));
        assertEquals("self", tip.variant());

        // Exactly 70% is not "low".
        var edge = TipEngine.tips(ctx(week(5, r(2000, 85, 21, 20, 4), 20, List.of(), Goal.MAINTAIN), null, null, 35,
                false, Goal.MAINTAIN));
        assertFalse(keys(edge).contains("fiber_low"));
    }

    @Test
    void weekTipsNeedFourFullDays() {
        var tips = TipEngine.tips(ctx(week(3, r(1000, 20, 5, 100, 12), 2, List.of(), Goal.MAINTAIN), null, null, 35,
                false, Goal.MAINTAIN));
        assertTrue(tips.stream().noneMatch(t -> t.scope() == TipEngine.Scope.WEEK));
    }

    @Test
    void praiseWhenFiberIsFine() {
        var tips = TipEngine.tips(ctx(week(6, r(2000, 85, 29, 20, 4), 20, List.of(), Goal.MAINTAIN), null, null, 35,
                false, Goal.MAINTAIN));
        assertTrue(keys(tips).contains("fiber_good"));
        assertTrue(keys(tips).contains("kcal_good"));
        assertTrue(keys(tips).contains("streak"));
    }

    @Test
    void sugarFromSweetsButNotFromFruit() {
        var sweets = List.of(new ItemRow("Шоколад молочный", 1000, 300, 2, 10), new ItemRow("Яблоко", 200, 60, 8, 1));
        var tips = TipEngine.tips(ctx(week(5, r(2000, 85, 29, 90, 4), 20, sweets, Goal.MAINTAIN), null, null, 35,
                false, Goal.MAINTAIN));
        var sugar = tips.stream().filter(t -> t.key().equals("sugar_over")).findFirst().orElseThrow();
        assertEquals("Шоколад молочный", sugar.params().get("top1"));

        var fruit = List.of(new ItemRow("Яблоко", 1000, 300, 30, 2), new ItemRow("Шоколад", 200, 60, 1, 2));
        assertFalse(keys(TipEngine.tips(ctx(week(5, r(2000, 85, 29, 90, 4), 20, fruit, Goal.MAINTAIN), null, null,
                35, false, Goal.MAINTAIN))).contains("sugar_over"));
    }

    @Test
    void lowEnergyForAChildIsForTheParent() {
        var tips = TipEngine.tips(ctx(week(5, r(1400, 60, 25, 20, 4), 20, List.of(), Goal.MAINTAIN), null, null, 13,
                true, Goal.MAINTAIN));
        var tip = tips.get(0);
        assertEquals("kcal_low", tip.key());
        assertEquals(TipEngine.Tone.CARE, tip.tone());
        assertEquals("parent", tip.variant());
        assertEquals("Маша", tip.params().get("name"));
    }

    @Test
    void neverWeightOrTooMuchForAMinor() {
        // Too much while losing: for an adult a nudge, for a teen nothing about kcal at all.
        var adult = TipEngine.tips(ctx(week(5, r(2600, 85, 29, 20, 4), 20, List.of(), Goal.LOSE), null, null, 35,
                false, Goal.LOSE));
        assertTrue(keys(adult).contains("kcal_over"));
        var teen = TipEngine.tips(ctx(week(5, r(2600, 85, 29, 20, 4), 20, List.of(), Goal.LOSE), null, null, 15,
                false, Goal.LOSE));
        assertTrue(keys(teen).stream().noneMatch(TipEngine.ADULT_ONLY::contains));
        assertTrue(teen.stream().allMatch(t -> t.variant().equals("teen")));
    }

    @Test
    void weightTrendOnlyTowardsTheGoal() {
        var w = week(5, r(1800, 85, 29, 20, 4), 20, List.of(), Goal.LOSE);
        var down = List.of(new StatsView.Weight(DAY.minusDays(20), 90), new StatsView.Weight(DAY.minusDays(10), 89.4),
                new StatsView.Weight(DAY, 88.8));
        var c = new TipEngine.Context(w, null, null, 0, false, 40, false, false, "А", Goal.LOSE, Set.of(), 80.0, down,
                true, false, List.of());
        assertTrue(keys(TipEngine.tips(c)).contains("weight_trend"));
        var up = List.of(down.get(2), down.get(1), new StatsView.Weight(DAY, 90));
        var c2 = new TipEngine.Context(w, null, null, 0, false, 40, false, false, "А", Goal.LOSE, Set.of(), 80.0, up,
                true, false, List.of());
        assertFalse(keys(TipEngine.tips(c2)).contains("weight_trend"));
    }

    @Test
    void proteinGapCountsAgainstTheTimeOfDay() {
        var w = week(2, r(2000, 85, 29, 20, 4), 20, List.of(), Goal.MAINTAIN);
        // 30 of 80 g at one o'clock is on track; at seven in the evening it is not.
        assertFalse(keys(TipEngine.tips(ctx(w, today(1500, 30), LocalTime.of(13, 0), 35, false, Goal.MAINTAIN)))
                .contains("protein_left"));
        var evening = TipEngine.tips(ctx(w, today(1500, 30), LocalTime.of(19, 0), 35, false, Goal.MAINTAIN));
        var tip = evening.stream().filter(t -> t.key().equals("protein_left")).findFirst().orElseThrow();
        assertEquals(50L, tip.params().get("left"));
        // A past day that was not logged in full says nothing.
        assertFalse(keys(TipEngine.tips(ctx(w, today(600, 10), null, 35, false, Goal.MAINTAIN)))
                .contains("protein_left"));
    }

    @Test
    void suggestsAFoodTheFamilyEats() {
        var w = week(2, r(2000, 85, 29, 20, 4), 20, List.of(), Goal.MAINTAIN);
        var base = ctx(w, today(1500, 30), LocalTime.of(19, 0), 35, false, Goal.MAINTAIN);
        var foods = List.of(
                new TipEngine.Candidate(java.util.UUID.randomUUID(), "Хлеб", 30, 250, 8, 2),
                new TipEngine.Candidate(java.util.UUID.randomUUID(), "Творог 5%", 200, 121, 17, 0),
                new TipEngine.Candidate(java.util.UUID.randomUUID(), "Яйцо", 55, 157, 12.7, 0));
        var c = new TipEngine.Context(base.week(), base.today(), base.now(), 7, true, 35, false, false, "Маша",
                Goal.MAINTAIN, Set.of(), null, List.of(), true, false, foods);
        var tip = TipEngine.tips(c).stream().filter(t -> t.key().equals("protein_food")).findFirst().orElseThrow();
        assertEquals("Творог 5%", tip.params().get("food"));
        assertEquals(200L, tip.params().get("grams"));
        assertEquals(34L, tip.params().get("gain"));
        assertFalse(keys(TipEngine.tips(c)).contains("protein_left"));
    }

    @Test
    void anEmptyMorningGetsAStart() {
        var w = week(2, r(2000, 85, 29, 20, 4), 20, List.of(), Goal.MAINTAIN);
        var empty = new StatsView.Day(java.time.LocalDate.of(2026, 12, 12), false, false, 0, 0, 0, 0, 0, 0, 0, 0,
                today(1500, 30).target(), null, null, 0, false);
        assertTrue(keys(TipEngine.tips(ctx(w, empty, LocalTime.of(9, 30), 35, false, Goal.MAINTAIN)))
                .contains("start_day"));
        assertFalse(keys(TipEngine.tips(ctx(w, empty, LocalTime.of(7, 30), 35, false, Goal.MAINTAIN)))
                .contains("start_day"));
    }

    @Test
    void breakfastProteinAndHabitsWithoutNumbers() {
        var w = week(5, r(2000, 85, 29, 20, 4), 8, List.of(), Goal.MAINTAIN);
        var c = new TipEngine.Context(w, null, null, 0, false, 14, false, true, "А", Goal.MAINTAIN,
                Set.of(Focus.ROUTINE), null, List.of(), true, false, List.of());
        var tip = TipEngine.tips(c).stream().filter(t -> t.key().equals("protein_breakfast")).findFirst()
                .orElseThrow();
        assertEquals("habits", tip.variant());
        assertTrue(tip.params().isEmpty(), "no numbers for a teen in habits mode");
    }
}
