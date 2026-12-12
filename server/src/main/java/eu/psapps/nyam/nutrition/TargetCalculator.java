package eu.psapps.nyam.nutrition;

import java.util.ArrayList;
import java.util.List;

/**
 * The day's targets for a person (docs/research.md 4, 10.3). Pure: no database, unit-tested.
 *
 * <p>Teens: deficits are milder (10–20 % of TEE, at most 500 kcal) and surpluses for gaining a bit larger, as the
 * paediatric guidelines suggest; whether a teen should lose at all is the parents' choice (the app shows growth
 * percentiles to inform it). For anyone a target never goes below BMR: it is clamped and a note says so.
 */
public final class TargetCalculator {

    private TargetCalculator() {}

    public static final String NOTE_CLAMPED_TO_BMR = "target_clamped_to_bmr";
    public static final String NOTE_TEEN_REFERENCES = "teen_references";
    public static final String NOTE_BREASTFEEDING = "breastfeeding";
    /** The day shows caffeine against its limit (focus CAFFEINE or BREASTFEEDING). */
    public static final String NOTE_TRACK_CAFFEINE = "track_caffeine";

    /** DGE: extra energy and protein a day while breastfeeding (first months, fully breastfed). */
    static final double LACTATION_KCAL = 500;
    static final double LACTATION_PROTEIN_G = 23;

    public static DailyTargets compute(Person p) {
        List<String> notes = new ArrayList<>();
        double bmr = Energy.bmr(p);
        double tee = Energy.tee(p);
        boolean teen = p.isTeen();
        if (teen) {
            notes.add(NOTE_TEEN_REFERENCES);
        }
        boolean lactation = p.focus().contains(Focus.BREASTFEEDING) && p.sex() == Sex.FEMALE;
        if (lactation) {
            notes.add(NOTE_BREASTFEEDING);
        }
        if (lactation || p.focus().contains(Focus.CAFFEINE)) {
            notes.add(NOTE_TRACK_CAFFEINE);
        }

        // While breastfeeding the milk needs the extra energy on top; losing weight stays slow (about 0.5 kg a week
        // at most), so the deficit is the slow one whatever pace was chosen.
        double kcal = switch (p.goal()) {
            case MAINTAIN -> tee;
            case LOSE -> tee - deficit(lactation ? Pace.SLOW : p.pace(), tee, teen);
            case GAIN -> tee + surplus(p.pace(), teen);
        } + (lactation ? LACTATION_KCAL : 0);
        if (kcal < bmr) {
            kcal = bmr;
            notes.add(NOTE_CLAMPED_TO_BMR);
        }
        kcal = Math.round(kcal / 10.0) * 10.0;

        double proteinPerKg;
        if (teen) {
            proteinPerKg = p.goal() == Goal.LOSE ? 1.2 : 0.9;
        } else {
            double base = p.ageYears() >= 65 ? 1.0 : 0.8;
            proteinPerKg = p.goal() == Goal.LOSE ? Math.max(base, 1.2) : base;
        }
        if (p.focus().contains(Focus.MORE_PROTEIN)) {
            proteinPerKg = Math.max(proteinPerKg, teen ? 1.2 : 1.4);
        }
        double protein = round1(proteinPerKg * p.weightKg() + (lactation ? LACTATION_PROTEIN_G : 0));
        double fat = round1(kcal * 0.30 / 9);
        double carbs = round1(Math.max(0, kcal - protein * 4 - fat * 9) / 4);
        double fiber = (teen ? Math.max(20, Math.round(kcal / 1000 * 10)) : 30)
                + (p.focus().contains(Focus.MORE_FIBER) ? 5 : 0);
        double sugarShare = p.focus().contains(Focus.LESS_SUGAR) ? 0.05 : 0.10;
        double salt = p.focus().contains(Focus.LESS_SALT) ? 5.0 : 6.0;

        return new DailyTargets(
                (int) kcal,
                (int) Math.round(bmr),
                (int) Math.round(tee),
                protein,
                fat,
                carbs,
                fiber,
                round1(kcal * sugarShare / 4),
                salt,
                ReferenceValues.waterMl(p.ageYears()) + (lactation ? ReferenceValues.LACTATION_WATER_ML : 0),
                lactation ? 200 : teen ? Math.round(3 * p.weightKg()) : 400,
                lactation ? ReferenceValues.lactation(ReferenceValues.micro(p.sex(), p.ageYears()))
                        : ReferenceValues.micro(p.sex(), p.ageYears()),
                p.ageYears() >= 18 ? "mifflin_st_jeor" : "schofield",
                List.copyOf(notes));
    }

    /** Daily deficit: a share of TEE with a cap. NORMAL is what the app did before paces existed. */
    static double deficit(Pace pace, double tee, boolean teen) {
        return switch (pace) {
            case SLOW -> Math.min(300, tee * 0.10);
            case NORMAL -> Math.min(500, tee * (teen ? 0.15 : 0.20));
            case FAST -> teen ? Math.min(500, tee * 0.20) : Math.min(750, tee * 0.25);
        };
    }

    static double surplus(Pace pace, boolean teen) {
        return switch (pace) {
            case SLOW -> 200;
            case NORMAL -> teen ? 400 : 300;
            case FAST -> 500;
        };
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
