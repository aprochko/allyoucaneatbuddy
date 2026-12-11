package eu.psapps.nyam.profile;

import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Person;
import eu.psapps.nyam.nutrition.Sex;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

public record Profile(
        UUID id,
        UUID userId,
        String name,
        Sex sex,
        LocalDate birthDate,
        double heightCm,
        double weightKg,
        double basePal,
        Goal goal,
        Double exerciseFactor,
        TeenView teenView,
        String color) {

    /** What a teen sees of their own profile (docs/research.md 10.5); parents always see everything. */
    public enum TeenView { FULL, NO_NUMBERS, HABITS }

    public int ageOn(LocalDate day) {
        return Period.between(birthDate, day).getYears();
    }

    public Person personOn(LocalDate day) {
        return new Person(sex, ageOn(day), weightKg, heightCm, basePal, goal);
    }
}
