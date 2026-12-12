package eu.psapps.nyam.review;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.stats.StatsCalculator;
import eu.psapps.nyam.stats.StatsCalculator.DayRow;
import eu.psapps.nyam.stats.StatsCalculator.DayTarget;
import eu.psapps.nyam.stats.StatsCalculator.ItemRow;
import eu.psapps.nyam.stats.StatsView;
import eu.psapps.nyam.stats.StatsView.Target;
import eu.psapps.nyam.tips.TipEngine;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

public class WeekReviewerTest {

    public static final LocalDate END = LocalDate.of(2026, 12, 11);

    public static StatsView week(Goal goal) {
        List<DayRow> days = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            days.add(new DayRow(END.minusDays(i), 1830, 64, 55, 230, 17.6, 54, 3.7, LocalTime.of(8, 0),
                    LocalTime.of(20, 0), 0));
        }
        return StatsCalculator.compute(new StatsCalculator.Input(END.minusDays(6), END, END.plusDays(1), days,
                List.of(), List.of(), List.of(new ItemRow("Паста с сыром", 3000, 20, 15, 100),
                        new ItemRow("Шоколад молочный", 1500, 150, 5, 20)),
                Map.of(), List.of(), new TreeSet<>(), d -> new DayTarget(new Target(2180, 100, 73, 282, 30, 55, 6,
                        1500), goal), Map.of(), List.of(), null, false));
    }

    @Test
    void sendsOnlyOurNumbers() {
        String ask = WeekReviewer.ask(week(Goal.LOSE), List.of(), WeekReviewer.Audience.SELF, "Алексей", 38);
        assertTrue(ask.contains("энергия 1830 / 2180 ккал"), ask);
        assertTrue(ask.contains("клетчатка 18 / 30 г"), ask);
        assertTrue(ask.contains("Паста с сыром, Шоколад молочный"), ask);
        assertTrue(ask.contains("снизить вес"), ask);
        assertTrue(ask.contains("на «вы»"));
    }

    @Test
    void neverTheWeightGoalForAMinor() {
        var tips = List.of(new TipEngine.Tip("fiber_low", TipEngine.Scope.WEEK, TipEngine.Tone.NUDGE, 50, "teen",
                Map.of()));
        String teen = WeekReviewer.ask(week(Goal.LOSE), tips, WeekReviewer.Audience.TEEN, "Маша", 14);
        assertFalse(teen.contains("снизить вес"), teen);
        assertTrue(teen.contains("Не упоминай вес"), teen);
        assertTrue(teen.contains("fiber_low"));
        String parent = WeekReviewer.ask(week(Goal.LOSE), tips, WeekReviewer.Audience.PARENT, "Маша", 14);
        assertFalse(parent.contains("снизить вес"), parent);
        assertTrue(parent.contains("ребёнка по имени Маша (14 лет)"), parent);
    }

    @Test
    void requestUsesMediumEffortAndFallbackOnlyWhereSupported() {
        String opus = WeekReviewer.params("claude-opus-5-5", "x").toString();
        assertTrue(opus.contains("server-side-fallback"), opus);
        assertTrue(opus.toLowerCase().contains("medium"), opus);
        assertFalse(WeekReviewer.params("claude-haiku-5-5", "x").toString().contains("server-side-fallback"));
    }
}
