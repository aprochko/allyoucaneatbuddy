package eu.psapps.nyam.nutrition;

import java.util.Set;

/** What the targets are computed from: one profile on one day, with the goal that was in force that day. */
public record Person(Sex sex, int ageYears, double weightKg, double heightCm, double basePal, Goal goal, Pace pace,
        Set<Focus> focus) {

    public Person {
        pace = pace == null ? Pace.NORMAL : pace;
        focus = focus == null ? Set.of() : Set.copyOf(focus);
    }

    public Person(Sex sex, int ageYears, double weightKg, double heightCm, double basePal, Goal goal) {
        this(sex, ageYears, weightKg, heightCm, basePal, goal, Pace.NORMAL, Set.of());
    }

    /** Teens are counted by the youth references (docs/research.md 10) until their 18th birthday. */
    public boolean isTeen() {
        return ageYears < 18;
    }
}
