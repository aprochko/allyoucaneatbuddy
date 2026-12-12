package eu.psapps.nyam.nutrition;

import java.util.List;

/**
 * Keys of micronutrients, the same in foods.nutrients (per 100 g), meal_items.nutrients (per item) and the targets.
 * The unit is part of the key so nothing is ever mixed up.
 */
public final class Nutrients {

    private Nutrients() {}

    public static final String CALCIUM = "calcium_mg";
    public static final String IRON = "iron_mg";
    public static final String IODINE = "iodine_ug";
    public static final String VITAMIN_D = "vitamin_d_ug";
    public static final String MAGNESIUM = "magnesium_mg";
    public static final String POTASSIUM = "potassium_mg";
    public static final String ZINC = "zinc_mg";
    public static final String FOLATE = "folate_ug";
    public static final String VITAMIN_B12 = "vitamin_b12_ug";
    public static final String VITAMIN_C = "vitamin_c_mg";

    /** Not a reference to reach but a limit: see DailyTargets.caffeineMaxMg. Kept by foods like the others. */
    public static final String CAFFEINE = "caffeine_mg";

    public static final List<String> TRACKED = List.of(CALCIUM, IRON, IODINE, VITAMIN_D, MAGNESIUM, POTASSIUM, ZINC,
            FOLATE, VITAMIN_B12, VITAMIN_C);
}
