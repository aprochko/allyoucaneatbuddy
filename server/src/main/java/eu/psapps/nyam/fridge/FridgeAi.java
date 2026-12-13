package eu.psapps.nyam.fridge;

import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import eu.psapps.nyam.ai.FoodRecognizer;
import eu.psapps.nyam.ai.Scope;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;

/** What Claude does for the fridge: reads photos of shelves against the stored list, and thinks of dishes. */
@Service
public class FridgeAi {

    public record SeenItem(
            @JsonPropertyDescription("The stored item's ref (f1, f2…) when this is a product already on the list, "
                    + "otherwise an empty string") String ref,
            @JsonPropertyDescription("Russian name as on a shopping list: «Куриное филе», «Молоко 3,5%», «Яйца»")
            String name,
            @JsonPropertyDescription("How much is there in the unit, estimated from packs and pieces; -1 if it "
                    + "cannot be told") double qty,
            @JsonPropertyDescription("g for solid food, ml for drinks and milk, pcs for things counted in pieces "
                    + "(eggs, vegetables, fruit, yoghurt cups)") Fridge.Unit unit,
            @JsonPropertyDescription("For pcs: grams of one piece (egg 60, zucchini 300, apple 180); -1 otherwise")
            double gramsPerUnit,
            @JsonPropertyDescription("Days until it should be eaten: a date printed on the pack if readable, "
                    + "otherwise a typical estimate for this food once at home (raw chicken 2, opened milk 4, eggs "
                    + "21, hard cheese 14, apples 14); -1 for long-lasting pantry food") int expiresInDays) {}

    public record Scan(
            @JsonPropertyDescription("Every food or drink product visible on the photos, one entry per product")
            List<SeenItem> items,
            @JsonPropertyDescription("One short Russian sentence for the person, or an empty string") String comment,
            @JsonPropertyDescription("True when the photos are not of food (see Scope)") boolean offTopic) {}

    public record Idea(
            @JsonPropertyDescription("Russian name of a simple home dish: «Омлет с кабачком»") String name,
            @JsonPropertyDescription("One short Russian sentence: what from the fridge it uses, first what spoils "
                    + "soon") String why) {}

    public record Ideas(@JsonPropertyDescription("2 or 3 different dishes") List<Idea> ideas) {}

    static final String SCAN = """
            You read photos of a family's fridge, freezer or kitchen shelves for a food app. Everything you write \
            is in Russian.

            - List every food product you can see, with an honest estimate of the amount (a 500 g pack, 6 eggs \
            left in a box of 10, about half a litre of milk). Group identical items into one entry.
            - The app keeps a list of what is at home (given with refs f1, f2…). When a product on the photo is \
            one of them, give its ref, so the app updates it instead of adding a duplicate; a different product \
            gets an empty ref.
            - A photo shows only part of the kitchen: never guess about what is not on it.
            """;

    static final String IDEAS = """
            You suggest home dishes from what a family has at home. Everything you write is in Russian.

            - 2 or 3 different simple dishes (15–45 minutes) that use mostly what is listed, first what spoils \
            soon; at most one or two products to buy.
            - Respect every «не ест / аллергия» strictly; lean towards «любит» and what the family often eats.
            - Each dish has a protein source and vegetables where possible.
            """;

    private final FoodRecognizer ai;

    public FridgeAi(FoodRecognizer ai) {
        this.ai = ai;
    }

    public boolean enabled() {
        return ai.enabled();
    }

    public Scan scan(List<FoodRecognizer.Image> images, String question) {
        return ai.ask(Scan.class, SCAN + Scope.RULES, images, question, 6000, BetaOutputConfig.Effort.LOW,
                Duration.ofSeconds(120));
    }

    public Ideas ideas(String question) {
        return ai.ask(Ideas.class, IDEAS + Scope.RULES, List.of(), question, 2000, BetaOutputConfig.Effort.LOW,
                Duration.ofSeconds(60));
    }
}
