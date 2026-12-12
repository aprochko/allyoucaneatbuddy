package eu.psapps.nyam.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/** What Claude returns for a photo or a description (structured output: the schema comes from these records). */
public record Recognition(
        @JsonPropertyDescription("Every distinct food or drink that was eaten; empty when there is no food.")
        List<Item> items,
        @JsonPropertyDescription("One short sentence in Russian about what is uncertain and worth checking (hidden oil, "
                + "sauce, a drink, the portion), or an empty string.")
        String comment,
        @JsonPropertyDescription("True when the request is not about food or eating at all (see Scope); then items "
                + "is empty and the comment politely declines.")
        boolean offTopic) {

    public record Item(
            @JsonPropertyDescription("Russian name, short and generic as in a food composition table, with the cooking "
                    + "method, e.g. «Гречка варёная», «Куриная грудка запечённая», «Борщ». A brand only if it is "
                    + "readable on a package.")
            String name,
            @JsonPropertyDescription("Edible amount in grams actually eaten (millilitres for drinks).")
            double grams,
            @JsonPropertyDescription("kcal per 100 g of the food as eaten") double kcal100,
            @JsonPropertyDescription("protein, g per 100 g") double protein100,
            @JsonPropertyDescription("fat, g per 100 g") double fat100,
            @JsonPropertyDescription("available carbohydrates without fiber, g per 100 g") double carbs100,
            @JsonPropertyDescription("sugars, g per 100 g") double sugar100,
            @JsonPropertyDescription("dietary fiber, g per 100 g") double fiber100,
            @JsonPropertyDescription("salt (not sodium), g per 100 g") double salt100,
            @JsonPropertyDescription("caffeine, mg per 100 g (coffee drinks, tea, cola, energy drinks, chocolate, "
                    + "cocoa); 0 when there is none. Espresso about 210, filter coffee 40, cappuccino 30, black tea 20, "
                    + "green tea 12, cola 10, energy drink 32, dark chocolate 80.") double caffeineMg100,
            @JsonPropertyDescription("0..1: how sure the identification and the amount are") double confidence) {}
}
