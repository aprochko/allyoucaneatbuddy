package eu.psapps.nyam.nutrition;

import java.util.List;
import java.util.Map;

/**
 * A profile's targets for one day. Grams, except kcal and waterMl. {@code micro} maps a nutrient key
 * (see {@link Nutrients}) to the reference intake. {@code notes} are keys the client turns into hints.
 */
public record DailyTargets(
        int kcal,
        int bmr,
        int tee,
        double proteinG,
        double fatG,
        double carbsG,
        double fiberG,
        double freeSugarMaxG,
        double saltMaxG,
        int waterMl,
        Map<String, Double> micro,
        String bmrFormula,
        List<String> notes) {}
