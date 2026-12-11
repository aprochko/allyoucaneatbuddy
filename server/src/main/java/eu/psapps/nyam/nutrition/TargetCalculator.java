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

    public static DailyTargets compute(Person p) {
        List<String> notes = new ArrayList<>();
        double bmr = Energy.bmr(p);
        double tee = Energy.tee(p);
        boolean teen = p.isTeen();
        if (teen) {
            notes.add(NOTE_TEEN_REFERENCES);
        }

        double kcal = switch (p.goal()) {
            case MAINTAIN -> tee;
            case LOSE -> tee - Math.min(500, tee * (teen ? 0.15 : 0.20));
            case GAIN -> tee + (teen ? 400 : 300);
        };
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
        double protein = round1(proteinPerKg * p.weightKg());
        double fat = round1(kcal * 0.30 / 9);
        double carbs = round1(Math.max(0, kcal - protein * 4 - fat * 9) / 4);
        double fiber = teen ? Math.max(20, Math.round(kcal / 1000 * 10)) : 30;

        return new DailyTargets(
                (int) kcal,
                (int) Math.round(bmr),
                (int) Math.round(tee),
                protein,
                fat,
                carbs,
                fiber,
                round1(kcal * 0.10 / 4),
                6.0,
                ReferenceValues.waterMl(p.ageYears()),
                ReferenceValues.micro(p.sex(), p.ageYears()),
                p.ageYears() >= 18 ? "mifflin_st_jeor" : "schofield",
                List.copyOf(notes));
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
