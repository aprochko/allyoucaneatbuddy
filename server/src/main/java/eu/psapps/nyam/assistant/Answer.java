package eu.psapps.nyam.assistant;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/** The assistant's turn (structured output: the schema comes from this record). */
public record Answer(
        @JsonPropertyDescription("The reply to the person in Russian: short, friendly, plain text without markdown "
                + "headings, at most about 8 lines.")
        String reply,
        @JsonPropertyDescription("Changes to the diary you propose, only when the person asks to correct something "
                + "(or clearly describes a mistake). The person confirms each with a tap. Empty list otherwise.")
        List<Change> changes,
        @JsonPropertyDescription("True when the person asks for something not about food, nutrition or this diary "
                + "(see Scope); then reply declines in one sentence and changes is empty.")
        boolean offTopic) {

    public enum Kind { SET_GRAMS, DELETE_ITEM, MOVE_ENTRY }

    public record Change(
            @JsonPropertyDescription("SET_GRAMS: new weight of one item; DELETE_ITEM: remove one item; MOVE_ENTRY: "
                    + "move the whole record the item belongs to into another meal.")
            Kind kind,
            @JsonPropertyDescription("The number of the item from the diary list (the N in #N).")
            int item,
            @JsonPropertyDescription("SET_GRAMS: the new weight in grams. 0 for other kinds.")
            double grams,
            @JsonPropertyDescription("MOVE_ENTRY: the key of the target meal from the meal list. Empty for other kinds.")
            String meal) {}
}
