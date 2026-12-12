package eu.psapps.nyam.tips;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** What Claude answers for the hourly advice (structured output). */
public record AiTip(
        @JsonPropertyDescription("false when there is nothing useful to say right now (then the rest is ignored)")
        boolean show,
        @JsonPropertyDescription("Title in Russian, at most 40 characters, with a concrete number where it fits, "
                + "e.g. «До нормы белка — 40 г»") String title,
        @JsonPropertyDescription("One or two short sentences in Russian, at most 140 characters: what to do next, "
                + "concretely") String text,
        @JsonPropertyDescription("POSITIVE for praise, NUDGE for a suggestion, CARE for a real concern") String tone,
        @JsonPropertyDescription("The id of a food from the list to suggest, or an empty string") String foodId,
        @JsonPropertyDescription("Grams of that food to suggest, or 0") double grams,
        @JsonPropertyDescription("The key of the meal to add it to (from the remaining meals), or an empty string")
        String meal) {}
