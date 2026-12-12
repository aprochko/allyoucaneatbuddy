package eu.psapps.nyam.nutrition;

import static eu.psapps.nyam.nutrition.Nutrients.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reference intakes per day by age group and sex: D-A-CH / DGE values as cited in docs/research.md 4 and 10.
 *
 * <p>TO VERIFY against the DGE reference-value tables (dge.de was not reachable when this was written): the
 * 10–12 group, vitamin C and zinc for teens, iron and iodine for teens. Change the numbers here only.
 */
public final class ReferenceValues {

    private ReferenceValues() {}

    public static Map<String, Double> micro(Sex sex, int age) {
        boolean m = sex == Sex.MALE;
        Map<String, Double> v = new LinkedHashMap<>();
        if (age < 13) {           // 10 to under 13
            v.put(CALCIUM, 1100.0);
            v.put(IRON, m ? 12.0 : 15.0);
            v.put(IODINE, 150.0);
            v.put(MAGNESIUM, m ? 230.0 : 250.0);
            v.put(POTASSIUM, 2900.0);
            v.put(ZINC, m ? 9.0 : 8.0);
            v.put(FOLATE, 240.0);
            v.put(VITAMIN_B12, 3.5);
            v.put(VITAMIN_C, 65.0);
        } else if (age < 15) {    // 13 to under 15
            v.put(CALCIUM, 1200.0);
            v.put(IRON, m ? 12.0 : 15.0);
            v.put(IODINE, 150.0);
            v.put(MAGNESIUM, 310.0);
            v.put(POTASSIUM, 3600.0);
            v.put(ZINC, m ? 12.0 : 10.0);
            v.put(FOLATE, 300.0);
            v.put(VITAMIN_B12, 4.0);
            v.put(VITAMIN_C, 85.0);
        } else if (age < 19) {    // 15 to under 19
            v.put(CALCIUM, 1200.0);
            v.put(IRON, m ? 12.0 : 15.0);
            v.put(IODINE, 150.0);
            v.put(MAGNESIUM, m ? 400.0 : 350.0);
            v.put(POTASSIUM, 4000.0);
            v.put(ZINC, m ? 14.0 : 11.0);
            v.put(FOLATE, 300.0);
            v.put(VITAMIN_B12, 4.0);
            v.put(VITAMIN_C, m ? 105.0 : 90.0);
        } else {                  // adults (DGE 2024: iron 11 men, 16 women before menopause, 14 after ~51)
            v.put(CALCIUM, 1000.0);
            v.put(IRON, m ? 11.0 : (age < 51 ? 16.0 : 14.0));
            v.put(IODINE, 150.0);
            v.put(MAGNESIUM, m ? 350.0 : 300.0);
            v.put(POTASSIUM, 4000.0);
            v.put(ZINC, m ? 14.0 : 8.0);
            v.put(FOLATE, 300.0);
            v.put(VITAMIN_B12, 4.0);
            v.put(VITAMIN_C, m ? 110.0 : 95.0);
        }
        v.put(VITAMIN_D, 20.0);   // without own synthesis from sunlight
        return v;
    }

    /** Drinks on top while breastfeeding (DGE: about 0.7 l more water a day for the milk). */
    public static final int LACTATION_WATER_ML = 700;

    /**
     * The breastfeeding references (DGE): where they are higher than the person's own, they replace them. Iodine 260 µg
     * (DGE also advises a supplement of 100 µg, a matter for the doctor), folate 450 µg, B12 5.5 µg, vitamin C 125 mg,
     * iron 16, zinc 11, magnesium 390, potassium 4400, calcium 1000.
     */
    public static Map<String, Double> lactation(Map<String, Double> own) {
        Map<String, Double> v = new LinkedHashMap<>(own);
        Map.of(CALCIUM, 1000.0, IRON, 16.0, IODINE, 260.0, MAGNESIUM, 390.0, POTASSIUM, 4400.0, ZINC, 11.0,
                FOLATE, 450.0, VITAMIN_B12, 5.5, VITAMIN_C, 125.0, VITAMIN_D, 20.0)
                .forEach((k, x) -> v.merge(k, x, Math::max));
        return v;
    }

    /** Recommended drinks per day, ml (DGE): teens 13–14 about 1.3 l, otherwise about 1.5 l. */
    public static int waterMl(int age) {
        return age < 15 ? 1300 : 1500;
    }
}
