package eu.psapps.nyam.diary;

import eu.psapps.nyam.food.Food;
import java.util.LinkedHashMap;
import java.util.Map;

/** Nutrient amounts of an item or a day (not per 100 g). */
public record Amounts(double kcal, double protein, double fat, double carbs, double sugar, double fiber, double salt,
        Map<String, Double> nutrients) {

    public static final Amounts ZERO = new Amounts(0, 0, 0, 0, 0, 0, 0, Map.of());

    public static Amounts of(Food food, double grams) {
        double k = grams / 100.0;
        Map<String, Double> micro = new LinkedHashMap<>();
        food.nutrients().forEach((key, v) -> micro.put(key, round(v * k, 3)));
        return new Amounts(round(food.kcal() * k, 1), round(food.protein() * k, 1), round(food.fat() * k, 1),
                round(food.carbs() * k, 1), round(orZero(food.sugar()) * k, 1), round(orZero(food.fiber()) * k, 1),
                round(orZero(food.salt()) * k, 2), micro);
    }

    public Amounts plus(Amounts o) {
        Map<String, Double> micro = new LinkedHashMap<>(nutrients);
        o.nutrients.forEach((key, v) -> micro.merge(key, v, Double::sum));
        micro.replaceAll((key, v) -> round(v, 3));
        return new Amounts(round(kcal + o.kcal, 1), round(protein + o.protein, 1), round(fat + o.fat, 1),
                round(carbs + o.carbs, 1), round(sugar + o.sugar, 1), round(fiber + o.fiber, 1),
                round(salt + o.salt, 2), micro);
    }

    private static double orZero(Double v) {
        return v == null ? 0 : v;
    }

    static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }
}
