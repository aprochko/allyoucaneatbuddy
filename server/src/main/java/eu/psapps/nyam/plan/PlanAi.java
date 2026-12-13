package eu.psapps.nyam.plan;

import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import eu.psapps.nyam.ai.FoodRecognizer;
import eu.psapps.nyam.ai.Scope;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;

/** What Claude plans: dishes for "cook now" and a week's menu (structured output: the schemas are these records). */
@Service
public class PlanAi {

    public record Ingredient(
            @JsonPropertyDescription("Russian name as on a shopping list: «Куриное филе», «Макароны сухие», «Брокколи»")
            String name,
            @JsonPropertyDescription("Raw weight in grams for the whole pot") double grams,
            @JsonPropertyDescription("True when it is at home: on the fridge list, on the photos or in the text")
            boolean atHome,
            @JsonPropertyDescription("The ref (f1, f2…) of the fridge list item it is taken from, otherwise an empty "
                    + "string") String fridge) {

        public Ingredient(String name, double grams, boolean atHome) {
            this(name, grams, atHome, "");
        }
    }

    public record Dish(
            @JsonPropertyDescription("Russian name of the finished dish, short: «Паста с курицей и брокколи»")
            String name,
            @JsonPropertyDescription("kcal per 100 g of the finished dish") double kcal100,
            @JsonPropertyDescription("protein, g per 100 g of the finished dish") double protein100,
            @JsonPropertyDescription("fat, g per 100 g") double fat100,
            @JsonPropertyDescription("available carbs without fiber, g per 100 g") double carbs100,
            @JsonPropertyDescription("sugars, g per 100 g") double sugar100,
            @JsonPropertyDescription("fiber, g per 100 g") double fiber100,
            @JsonPropertyDescription("salt, g per 100 g") double salt100,
            @JsonPropertyDescription("Ingredients for one pot that feeds the eaters of this meal (raw weights)")
            List<Ingredient> ingredients,
            @JsonPropertyDescription("Weight of the finished dish in grams that these ingredients give (pasta and "
                    + "rice absorb water, meat loses some)") double yieldGrams,
            @JsonPropertyDescription("One short sentence in Russian: why this dish (what from home it uses, what it "
                    + "adds to the day: protein, fiber)") String why) {}

    public record HomeItem(
            @JsonPropertyDescription("Russian name of a food seen on the photos or named in the text") String name,
            @JsonPropertyDescription("Grams if they can be told (a pack of 500 g, about 3 eggs = 165), -1 if not")
            double grams) {}

    public record Now(
            @JsonPropertyDescription("2 or 3 different dishes for this meal, ordered by how well they fit; empty when "
                    + "off topic") List<Dish> dishes,
            @JsonPropertyDescription("What is at home according to the photos and the text") List<HomeItem> home,
            @JsonPropertyDescription("One or two short sentences in Russian for the person, or an empty string")
            String comment,
            @JsonPropertyDescription("True when the request is not about food or cooking (see Scope)")
            boolean offTopic) {}

    public record WeekMeal(
            @JsonPropertyDescription("Day number 1…7 as listed in the request") int day,
            @JsonPropertyDescription("Meal key from the request: BREAKFAST, LUNCH, DINNER or SNACK") String meal,
            Dish dish,
            @JsonPropertyDescription("Names of who eats it, from the list of people; usually everyone who plans "
                    + "this meal") List<String> eaters) {}

    public record Week(
            @JsonPropertyDescription("Every requested meal of every requested day, one dish each") List<WeekMeal> meals,
            @JsonPropertyDescription("What is at home according to the photos and the text") List<HomeItem> home,
            @JsonPropertyDescription("One or two short sentences in Russian for the family, or an empty string")
            String comment,
            @JsonPropertyDescription("True when the request is not about food or cooking (see Scope)")
            boolean offTopic) {}

    static final String RULES = """
            You plan home cooking for a family that keeps a food diary in an app. Everything you write is in Russian.

            - Use what is at home first: the fridge list («Холодильник», with refs and how many days each product \
            keeps — what spoils soonest goes first), photos of the fridge or shelves, the text. Mark such \
            ingredients atHome, and give the fridge ref of an ingredient taken from the list. \
            Buy little: ordinary products of a German or Russian supermarket.
            - Dishes are simple home food that this family eats (see «Часто едят»), 15–45 minutes of cooking on a \
            weekday; one shared dish per meal for everyone who eats it — the app sizes each person's portion from \
            their own targets, so do not plan different dishes per person.
            - Respect every «не ест / аллергия» strictly, for the whole dish if that person eats it; lean towards \
            «любит».
            - Balance: each main meal has a protein source and vegetables or fruit; whole grains and legumes where \
            they fit; little added sugar; salt moderate. When someone breastfeeds: fish once or twice a week, no \
            raw fish, raw meat or raw-milk cheese, no alcohol in sauces.
            - Values per 100 g of the finished dish from standard composition data; ingredient weights raw, for \
            one pot that feeds the eaters (the app tells you their portions in grams of finished dish).
            - For a week: vary dishes; cooking once for two days is fine (the same dish on two consecutive \
            dinners, or dinner leftovers for the next lunch) — say so in why; breakfasts may repeat more.
            """;

    private final FoodRecognizer ai;

    public PlanAi(FoodRecognizer ai) {
        this.ai = ai;
    }

    public boolean enabled() {
        return ai.enabled();
    }

    public Now now(List<FoodRecognizer.Image> images, String question) {
        return ai.ask(Now.class, RULES + Scope.RULES, images, question, 8000, BetaOutputConfig.Effort.LOW,
                Duration.ofSeconds(120));
    }

    public Week week(List<FoodRecognizer.Image> images, String question) {
        return ai.ask(Week.class, RULES + Scope.RULES, images, question, 20000, BetaOutputConfig.Effort.LOW,
                Duration.ofMinutes(8));
    }
}
