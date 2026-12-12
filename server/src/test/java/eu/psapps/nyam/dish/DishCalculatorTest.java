package eu.psapps.nyam.dish;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import eu.psapps.nyam.dish.DishCalculator.Part;
import eu.psapps.nyam.food.Food;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DishCalculatorTest {

    private static Food food(String name, double kcal, double p, double f, double c, Double fiber,
            Map<String, Double> micros) {
        return new Food(null, "BASE", name, null, null, kcal, p, f, c, null, fiber, null, micros);
    }

    private final Food buckwheat = food("Гречка сухая", 308, 12.6, 3.3, 57.1, 11.3, Map.of("iron", 6.7));
    private final Food butter = food("Масло", 748, 0.5, 82.5, 0.8, null, Map.of());

    @Test
    void spreadsTheRawSumOverTheRawWeight() {
        // 100 g buckwheat + 10 g butter = 110 g: 308 + 74.8 kcal.
        Food d = DishCalculator.per100("Каша", List.of(new Part(buckwheat, 100), new Part(butter, 10)), null);
        assertThat(d.kcal()).isEqualTo(348.0); // 382.8 / 110 * 100
        assertThat(d.fat()).isEqualTo(10.5); // (3.3 + 8.25) / 1.1
        assertThat(d.source()).isEqualTo("USER");
        assertThat(d.name()).isEqualTo("Каша");
    }

    @Test
    void cookedWeightDilutesEverything() {
        // Buckwheat soaks up water: 100 g dry become 300 g cooked.
        Food d = DishCalculator.per100("Гречка варёная", List.of(new Part(buckwheat, 100)), 300.0);
        assertThat(d.kcal()).isEqualTo(102.7);
        assertThat(d.protein()).isEqualTo(4.2);
        assertThat(d.nutrients()).containsEntry("iron", 2.233);
    }

    @Test
    void optionalValuesAreKnownWhenAnyIngredientKnowsThem() {
        Food d = DishCalculator.per100("Каша", List.of(new Part(buckwheat, 100), new Part(butter, 10)), null);
        assertThat(d.fiber()).isEqualTo(10.27); // only buckwheat knows fiber
        assertThat(d.sugar()).isNull(); // nobody knows sugar
    }

    @Test
    void anEmptyDishIsRejected() {
        assertThatThrownBy(() -> DishCalculator.per100("x", List.of(), null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
