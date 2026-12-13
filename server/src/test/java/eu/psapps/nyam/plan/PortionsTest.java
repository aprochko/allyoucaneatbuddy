package eu.psapps.nyam.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The cases of prototypes/prototype-epic-plan.mjs, on the real code. */
class PortionsTest {

    static final List<String> STD = List.of("BREAKFAST", "LUNCH", "DINNER", "SNACK");
    static final List<String> TEEN = List.of("BREAKFAST", "school", "LUNCH", "DINNER");

    @Test
    void sharesAddUpToOneWithOwnMeals() {
        var s = Portions.shares(TEEN);
        assertThat(s.values().stream().mapToDouble(Double::doubleValue).sum()).isCloseTo(1, within(1e-9));
        assertThat(s.get("school")).isPositive().isLessThan(s.get("LUNCH"));
    }

    @Test
    void oneDishThreePortionsByEachOnesTargets() {
        int dad = Portions.planned(150, 2600, STD, "DINNER");
        int mom = Portions.planned(150, 2360, STD, "DINNER");
        int teen = Portions.planned(150, 1860, TEEN, "DINNER");
        assertThat(dad).isEqualTo(520);
        assertThat(mom).isEqualTo(470);
        assertThat(teen).isEqualTo(370);
    }

    @Test
    void cookNowCountsWhatWasEatenAndKeepsLaterMeals() {
        double left = Portions.leftForNow(2600, 1900, STD, "DINNER");
        assertThat(Portions.gramsFor(150, left)).isBetween(80, 519);
        assertThat(Portions.gramsFor(150, Portions.leftForNow(2600, 2600, STD, "DINNER"))).isNull();
        assertThat(Portions.gramsFor(150, Portions.leftForNow(2600, 0, STD, "BREAKFAST"))).isEqualTo(430);
    }

    @Test
    void portionsStaySane() {
        assertThat(Portions.gramsFor(30, 900)).isEqualTo(700);
        assertThat(Portions.gramsFor(600, 300)).isEqualTo(80);
    }

    @Test
    void dayCheckUsesTheCorridor() {
        assertThat(Portions.check(2300, 2360)).isEqualTo(Portions.Status.OK);
        assertThat(Portions.check(1950, 2360)).isEqualTo(Portions.Status.LOW);
        assertThat(Portions.check(2700, 2360)).isEqualTo(Portions.Status.HIGH);
    }

    @Test
    void shoppingScalesSumsAndTakesOffWhatIsAtHome() {
        var pasta = List.of(new Portions.Ingredient("Макароны сухие", 300),
                new Portions.Ingredient("Куриное филе", 400), new Portions.Ingredient("Брокколи", 300),
                new Portions.Ingredient("Сливки 10%", 200));
        var dinner = new Portions.Cooked(pasta, 1200, 1360);
        var list = Portions.shopping(List.of(dinner, dinner), List.of(
                new Portions.Home("макароны сухие", null), new Portions.Home("Куриное  филе (охл.)", 300.0)));
        assertThat(list).extracting(Portions.Line::name).doesNotContain("Макароны сухие");
        assertThat(list).filteredOn(l -> l.name().equals("Куриное филе")).extracting(Portions.Line::grams)
                .containsExactly(650);
        assertThat(list).allSatisfy(l -> assertThat(l.grams() % 50).isZero());
    }

    @Test
    void nobodyEatingAddsNothing() {
        var c = new Portions.Cooked(List.of(new Portions.Ingredient("Рис", 300)), 900, 0);
        assertThat(Portions.shopping(List.of(c), List.of())).isEmpty();
    }
}
