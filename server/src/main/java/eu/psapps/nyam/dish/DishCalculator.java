package eu.psapps.nyam.dish;

import eu.psapps.nyam.food.Food;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A dish's values per 100 g from what went into it. Pure. */
public final class DishCalculator {

    private DishCalculator() {}

    public record Part(Food food, double grams) {}

    /**
     * Sums the ingredients and spreads them over the dish's weight: the cooked weight when given (water boils off or
     * soaks in), else the raw sum. An optional nutrient (sugar, fiber, salt, micros) stays unknown only when no
     * ingredient knows it; otherwise the known parts are summed.
     */
    public static Food per100(String name, List<Part> parts, Double cookedGrams) {
        double raw = parts.stream().mapToDouble(Part::grams).sum();
        double weight = cookedGrams != null && cookedGrams > 0 ? cookedGrams : raw;
        if (parts.isEmpty() || weight <= 0) {
            throw new IllegalArgumentException("empty dish");
        }
        double k = 100 / weight;
        Map<String, Double> micros = new TreeMap<>();
        for (Part p : parts) {
            p.food().nutrients().forEach((key, v) -> {
                if (v != null) {
                    micros.merge(key, v * p.grams() / 100, Double::sum);
                }
            });
        }
        micros.replaceAll((key, v) -> round(v * k, 3));
        return new Food(null, "USER", name,
                null, null,
                round(sum(parts, Food::kcal) * k, 1),
                round(sum(parts, Food::protein) * k, 2),
                round(sum(parts, Food::fat) * k, 2),
                round(sum(parts, Food::carbs) * k, 2),
                optional(parts, Food::sugar, k, 2),
                optional(parts, Food::fiber, k, 2),
                optional(parts, Food::salt, k, 3),
                micros);
    }

    private static double sum(List<Part> parts, java.util.function.ToDoubleFunction<Food> f) {
        return parts.stream().mapToDouble(p -> f.applyAsDouble(p.food()) * p.grams() / 100).sum();
    }

    private static Double optional(List<Part> parts, java.util.function.Function<Food, Double> f, double k, int digits) {
        if (parts.stream().allMatch(p -> f.apply(p.food()) == null)) {
            return null;
        }
        double s = parts.stream().filter(p -> f.apply(p.food()) != null)
                .mapToDouble(p -> f.apply(p.food()) * p.grams() / 100).sum();
        return round(s * k, digits);
    }

    static double round(double v, int digits) {
        double m = Math.pow(10, digits);
        return Math.round(v * m) / m;
    }
}
