package eu.psapps.nyam.review;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/** Claude's review of a week (structured output: the schema comes from this record). */
public record Review(
        @JsonPropertyDescription("A short heading in Russian, up to 6 words, about the week as a whole.")
        String title,
        @JsonPropertyDescription("Two or three sentences in Russian: what went well this week, with the numbers "
                + "from the data.")
        String good,
        @JsonPropertyDescription("One or two concrete next steps in Russian, each one sentence, about food, not "
                + "about the person.")
        List<String> steps,
        @JsonPropertyDescription("One idea of a simple dish or snack in Russian that serves the steps, built from "
                + "foods this family already eats.")
        String idea) {}
