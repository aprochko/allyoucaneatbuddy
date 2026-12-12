package eu.psapps.nyam.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import eu.psapps.nyam.assistant.Answer.Change;
import eu.psapps.nyam.assistant.Answer.Kind;
import eu.psapps.nyam.diary.Amounts;
import eu.psapps.nyam.diary.DiaryController;
import eu.psapps.nyam.diary.DiaryRepository.Entry;
import eu.psapps.nyam.diary.DiaryRepository.Item;
import eu.psapps.nyam.diary.EntrySource;
import eu.psapps.nyam.diary.MealSlot;
import eu.psapps.nyam.nutrition.DailyTargets;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Sex;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.review.WeekReviewer.Audience;
import eu.psapps.nyam.review.WeekReviewerTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AssistantControllerTest {

    static final LocalDate DAY = WeekReviewerTest.END;
    static final List<MealSlot> MEALS = List.of(new MealSlot("BREAKFAST", null, null),
            new MealSlot("LUNCH", null, null), new MealSlot("school", "Обед в школе", null));

    static Item item(String name, double grams, double kcal) {
        return new Item(UUID.randomUUID(), null, name, grams, new Amounts(kcal, 5, 3, 20, 4, 2, 0.3, Map.of()));
    }

    final Entry breakfast = new Entry(UUID.randomUUID(), UUID.randomUUID(), DAY, Instant.parse("2026-12-11T07:30:00Z"),
            "BREAKFAST", EntrySource.TEXT, null, null, List.of(),
            List.of(item("Овсянка на молоке", 250, 255), item("Банан", 120, 107)));
    final Entry lunch = new Entry(UUID.randomUUID(), UUID.randomUUID(), DAY, Instant.parse("2026-12-11T11:00:00Z"),
            "LUNCH", EntrySource.PHOTO, null, null, List.of(), List.of(item("Борщ", 300, 147)));
    final List<AssistantController.Ref> refs = AssistantController.refs(List.of(breakfast, lunch));

    static Profile person(LocalDate birth) {
        return new Profile(UUID.randomUUID(), UUID.randomUUID(), "Маша", Sex.FEMALE, birth, 160, 50, 1.6, Goal.LOSE,
                null, Profile.TeenView.FULL, null);
    }

    @Test
    void itemsAreNumberedAcrossEntriesInOrder() {
        assertThat(refs).extracting(r -> r.item().name()).containsExactly("Овсянка на молоке", "Банан", "Борщ");
    }

    @Test
    void proposalsCarryRealIdsAndDropNonsense() {
        var out = AssistantController.proposals(List.of(
                new Change(Kind.SET_GRAMS, 3, 400, ""), // borscht 300 → 400 g
                new Change(Kind.DELETE_ITEM, 2, 0, ""), // the banana
                new Change(Kind.MOVE_ENTRY, 3, 0, "school"), // lunch → school lunch
                new Change(Kind.SET_GRAMS, 9, 100, ""), // no item #9
                new Change(Kind.SET_GRAMS, 1, 9000, ""), // not a portion
                new Change(Kind.SET_GRAMS, 1, 250, ""), // no change
                new Change(Kind.MOVE_ENTRY, 1, 0, "DINNER"), // not this person's meal
                new Change(Kind.MOVE_ENTRY, 1, 0, "BREAKFAST"), // already there
                new Change(Kind.DELETE_ITEM, 2, 0, "")), // the same twice
                refs, MEALS);
        assertThat(out).hasSize(3);
        assertThat(out.get(0)).satisfies(p -> {
            assertThat(p.kind()).isEqualTo(Kind.SET_GRAMS);
            assertThat(p.itemId()).isEqualTo(lunch.items().getFirst().id());
            assertThat(p.fromGrams()).isEqualTo(300);
            assertThat(p.grams()).isEqualTo(400);
        });
        assertThat(out.get(1).itemId()).isEqualTo(breakfast.items().get(1).id());
        assertThat(out.get(2)).satisfies(p -> {
            assertThat(p.entryId()).isEqualTo(lunch.id());
            assertThat(p.itemId()).isNull();
            assertThat(p.meal()).isEqualTo("school");
            assertThat(p.fromMeal()).isEqualTo("LUNCH");
        });
    }

    String context(Profile p, Audience audience, boolean canEdit) {
        var targets = new DailyTargets(2180, 1400, 2100, 100, 73, 282, 30, 50, 6, 1500, 400, Map.of(), "mifflin", List.of());
        var day = new DiaryController.DayView(DAY, MEALS, List.of(breakfast, lunch),
                breakfast.items().get(0).amounts().plus(breakfast.items().get(1).amounts())
                        .plus(lunch.items().getFirst().amounts()), targets);
        return AssistantController.context(p, DAY, day, refs, WeekReviewerTest.week(Goal.LOSE), audience, canEdit,
                ZoneId.of("Europe/Berlin"), null);
    }

    @Test
    void contextHasTheNumberedDayTotalsAndWeek() {
        String c = context(person(LocalDate.of(1990, 1, 1)), Audience.SELF, true);
        assertThat(c).contains("#1 [Завтрак, 08:30] Овсянка на молоке — 250 г: 255 ккал")
                .contains("#3 [Обед, 12:00] Борщ — 300 г")
                .contains("school = Обед в школе")
                .contains("энергия 509 / 2180 ккал")
                .contains("полных дней")
                .contains("Цель: снизить вес")
                .doesNotContain("только для чтения");
    }

    @Test
    void aMinorHearsNothingAboutWeightAndAReaderCannotEdit() {
        String c = context(person(LocalDate.of(2012, 5, 1)), Audience.TEEN, false);
        assertThat(c).contains("Не говори о весе").doesNotContain("Цель:").contains("только для чтения");
    }

    @Test
    void requestIsQuickAndKeepsTheTalk() {
        var params = Assistant.params("claude-opus-5-5", "ctx", List.of(new Assistant.Turn(true, "борщ был 400 г"),
                new Assistant.Turn(false, "Предлагаю поправить борщ на 400 г."),
                new Assistant.Turn(true, "и что на ужин?")));
        String body = params.toString();
        assertThat(body.toLowerCase()).contains("low");
        assertThat(body).contains("борщ был 400 г", "Предлагаю поправить", "и что на ужин?", "server-side-fallback");
    }

    @Test
    void aGoalProposalKeepsSaneValuesAndSkipsNoChange() {
        var p = person(LocalDate.of(1990, 1, 1));
        var current = new eu.psapps.nyam.goal.GoalPeriod(UUID.randomUUID(), p.id(), DAY, Goal.LOSE,
                eu.psapps.nyam.nutrition.Pace.NORMAL, 55.0, java.util.Set.of(eu.psapps.nyam.nutrition.Focus.MORE_FIBER),
                "после родов");
        var same = new Answer.GoalChange(Goal.LOSE, eu.psapps.nyam.nutrition.Pace.NORMAL, 55,
                List.of(eu.psapps.nyam.nutrition.Focus.MORE_FIBER));
        assertThat(AssistantController.goal(List.of(same), p, current)).isEmpty();
        var bf = new Answer.GoalChange(Goal.LOSE, eu.psapps.nyam.nutrition.Pace.NORMAL, 55,
                List.of(eu.psapps.nyam.nutrition.Focus.MORE_FIBER, eu.psapps.nyam.nutrition.Focus.BREASTFEEDING,
                        eu.psapps.nyam.nutrition.Focus.CAFFEINE));
        var out = AssistantController.goal(List.of(bf), p, current).orElseThrow();
        assertThat(out.kind()).isEqualTo(Kind.SET_GOAL);
        assertThat(out.goal().focus()).contains(eu.psapps.nyam.nutrition.Focus.BREASTFEEDING,
                eu.psapps.nyam.nutrition.Focus.CAFFEINE, eu.psapps.nyam.nutrition.Focus.MORE_FIBER);
        assertThat(out.goal().note()).isEqualTo("после родов");
        assertThat(AssistantController.goal(List.of(new Answer.GoalChange(Goal.MAINTAIN, null, 400, List.of())), p,
                current).orElseThrow().goal().targetWeightKg()).isNull();
        assertThat(AssistantController.goal(List.of(), p, current)).isEmpty();
    }

    @Test
    void contextShowsTheGoalSettingAndCaffeine() {
        String c = context(person(LocalDate.of(1990, 1, 1)), Audience.SELF, true);
        assertThat(c).contains("Текущая настройка целей: goal=LOSE").contains("Кофеин за день: 0 мг (до 400 мг");
    }
}
