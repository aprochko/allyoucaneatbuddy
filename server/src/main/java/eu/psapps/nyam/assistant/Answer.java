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
        @JsonPropertyDescription("A new goal setting you propose, only when the person asks to change their goals "
                + "(goal, pace, target weight, what to focus on). At most one element, with the WHOLE new setting: "
                + "keep from the current setting what the person did not ask to change. The person confirms it with "
                + "a tap. Empty list otherwise.")
        List<GoalChange> goals,
        @JsonPropertyDescription("True when the person asks for something not about food, nutrition or this diary "
                + "(see Scope); then reply declines in one sentence and changes is empty.")
        boolean offTopic) {

    /** SET_GOAL comes only from {@link #goals}, never from changes. */
    public enum Kind { SET_GRAMS, DELETE_ITEM, MOVE_ENTRY, SET_GOAL }

    public record GoalChange(
            @JsonPropertyDescription("LOSE, MAINTAIN or GAIN weight.")
            eu.psapps.nyam.nutrition.Goal goal,
            @JsonPropertyDescription("SLOW, NORMAL or FAST: how fast to lose or gain; NORMAL for MAINTAIN.")
            eu.psapps.nyam.nutrition.Pace pace,
            @JsonPropertyDescription("Target weight in kg for LOSE or GAIN; 0 when none or MAINTAIN.")
            double targetWeightKg,
            @JsonPropertyDescription("What matters besides the goal. BREASTFEEDING: the person breastfeeds (targets "
                    + "get the lactation references); CAFFEINE: show caffeine on the day against its limit; "
                    + "MORE_PROTEIN, MORE_FIBER, LESS_SUGAR, LESS_SALT change the numbers; MORE_VEGETABLES, SPORT, "
                    + "ROUTINE only steer advice.")
            List<eu.psapps.nyam.nutrition.Focus> focus) {}

    public record Change(
            @JsonPropertyDescription("SET_GRAMS: new weight of one item; DELETE_ITEM: remove one item; MOVE_ENTRY: "
                    + "move the whole record the item belongs to into another meal. Never SET_GOAL here.")
            Kind kind,
            @JsonPropertyDescription("The number of the item from the diary list (the N in #N).")
            int item,
            @JsonPropertyDescription("SET_GRAMS: the new weight in grams. 0 for other kinds.")
            double grams,
            @JsonPropertyDescription("MOVE_ENTRY: the key of the target meal from the meal list. Empty for other kinds.")
            String meal) {}
}
