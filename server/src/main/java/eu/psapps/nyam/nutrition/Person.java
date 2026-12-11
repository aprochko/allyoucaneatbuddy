package eu.psapps.nyam.nutrition;

/** What the targets are computed from: one profile on one day. */
public record Person(Sex sex, int ageYears, double weightKg, double heightCm, double basePal, Goal goal) {

    /** Teens are counted by the youth references (docs/research.md 10) until their 18th birthday. */
    public boolean isTeen() {
        return ageYears < 18;
    }
}
