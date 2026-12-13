package eu.psapps.nyam.plan;

import static org.assertj.core.api.Assertions.assertThat;

import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Sex;
import eu.psapps.nyam.profile.Profile;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlanControllerTest {

    static Profile person(String name) {
        return new Profile(UUID.randomUUID(), null, name, Sex.FEMALE, LocalDate.of(1990, 1, 1), 165, 60, 1.5,
                Goal.MAINTAIN, null, Profile.TeenView.FULL, null);
    }

    final Profile mom = person("Мама");
    final Profile masha = person("Маша");

    @Test
    void eatersByNameAndEveryoneWhenNoneMatch() {
        assertThat(PlanController.named(List.of(mom, masha), List.of("маша"))).containsExactly(masha);
        assertThat(PlanController.named(List.of(mom, masha), List.of("Кто-то"))).containsExactly(mom, masha);
        assertThat(PlanController.named(List.of(mom, masha), null)).containsExactly(mom, masha);
    }

    @Test
    void atHomeIsWhatThePhotosShowedAndWhatThePlannerMarked() {
        var dish = new PlanAi.Dish("Омлет", 150, 10, 11, 2, 1, 0, 0.5, List.of(
                new PlanAi.Ingredient("Яйца", 300, true), new PlanAi.Ingredient("Молоко", 100, false)), 380, "");
        var home = PlanController.home(List.of(new PlanAi.HomeItem("Сыр", 200), new PlanAi.HomeItem("Яйца", -1)),
                List.of(new PlanAi.WeekMeal(1, "BREAKFAST", dish, List.of())));
        assertThat(home).containsExactly(new Portions.Home("Сыр", 200.0), new Portions.Home("Яйца", null));
    }

    @Test
    void fridgeRefsBecomeIdsAndTheFridgeCountsAsHome() {
        var chicken = new eu.psapps.nyam.fridge.Fridge.Item(UUID.randomUUID(), "Куриное филе", 500.0,
                eu.psapps.nyam.fridge.Fridge.Unit.g, null, null, false);
        var eggs = new eu.psapps.nyam.fridge.Fridge.Item(UUID.randomUUID(), "Яйца", 4.0,
                eu.psapps.nyam.fridge.Fridge.Unit.pcs, 60.0, null, false);
        var dish = new PlanAi.Dish("Омлет с курицей", 180, 14, 12, 2, 1, 0.5, 1, List.of(
                new PlanAi.Ingredient("Курица", 200, false, "f1"), new PlanAi.Ingredient("Яйца", 240, true, "f2"),
                new PlanAi.Ingredient("Лук", 80, false, "f7")), 480, "");
        var mapped = PlanController.fromFridge(dish, List.of(chicken, eggs));
        assertThat(mapped.ingredients()).extracting(PlanAi.Ingredient::fridge)
                .containsExactly(chicken.id().toString(), eggs.id().toString(), "");
        assertThat(mapped.ingredients().getFirst().atHome()).isTrue();
        assertThat(PlanRepository.ingredients(mapped)).extracting(Portions.Ingredient::fridgeId)
                .containsExactly(chicken.id(), eggs.id(), null);

        var home = PlanController.home(List.of(new PlanAi.HomeItem("яйца", 600)), List.of(), List.of(chicken, eggs));
        assertThat(home).extracting(Portions.Home::name, Portions.Home::grams).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Куриное филе", 500.0),
                org.assertj.core.groups.Tuple.tuple("Яйца", 240.0));
    }
}
