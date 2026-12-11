package eu.psapps.nyam.food;

import java.util.Map;
import java.util.UUID;

/** Values per 100 g. {@code nutrients}: micronutrients by the keys of Nutrients. */
public record Food(
        UUID id,
        String source,
        String name,
        String brand,
        String barcode,
        double kcal,
        double protein,
        double fat,
        double carbs,
        Double sugar,
        Double fiber,
        Double salt,
        Map<String, Double> nutrients) {}
