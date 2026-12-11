package eu.psapps.nyam.diary;

import java.time.LocalTime;

/**
 * One meal of a profile's day. {@code name} is null for a standard slot that keeps its standard name (the app
 * translates the key); {@code startsAt}: from this time of day on new food goes here by default (null: never guessed).
 */
public record MealSlot(String key, String name, LocalTime startsAt) {

    public static boolean standard(String key) {
        for (MealType t : MealType.values()) {
            if (t.name().equals(key)) {
                return true;
            }
        }
        return false;
    }
}
