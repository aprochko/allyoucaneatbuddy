package eu.psapps.nyam.nutrition;

/**
 * Resting and total energy expenditure, kcal/day (docs/research.md 4, 10.2).
 *
 * <ul>
 *   <li>18 and older: Mifflin-St Jeor.</li>
 *   <li>10–17: Schofield (1985) by weight; Mifflin was derived on adults and does not fit growing teens.</li>
 *   <li>3–9: Schofield, for completeness (the app is meant for 12+).</li>
 * </ul>
 */
public final class Energy {

    private Energy() {}

    public static double bmr(Person p) {
        double w = p.weightKg();
        boolean male = p.sex() == Sex.MALE;
        if (p.ageYears() >= 18) {
            return 10 * w + 6.25 * p.heightCm() - 5 * p.ageYears() + (male ? 5 : -161);
        }
        if (p.ageYears() >= 10) {
            return male ? 17.686 * w + 658.2 : 13.384 * w + 692.6;
        }
        return male ? 22.706 * w + 504.3 : 20.315 * w + 485.9;
    }

    /** Total energy expenditure without logged workouts: BMR × the profile's base PAL. */
    public static double tee(Person p) {
        return bmr(p) * p.basePal();
    }

    /**
     * Net kcal of an activity, above rest (docs/research.md 11.3): (MET − 1) × the person's own resting kcal per
     * minute × minutes. For teens {@code met} is the Youth Compendium METy, which is defined against Schofield BMR,
     * so the same formula holds for both.
     */
    public static double netActivityKcal(Person p, double met, double minutes) {
        return Math.max(0, met - 1) * bmr(p) / 1440.0 * minutes;
    }

    /** Share of net workout kcal added to the day's target by default (11.4). */
    public static double defaultExerciseFactor(Person p) {
        return p.isTeen() ? 0.9 : 0.65;
    }
}
