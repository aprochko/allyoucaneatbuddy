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
}
