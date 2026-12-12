package eu.psapps.nyam.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The nutrition table of a package as Claude reads it from a photo (structured output). */
public record Label(
        @JsonPropertyDescription("false when the photo shows no nutrition table") boolean found,
        @JsonPropertyDescription("What the product is, in Russian, short, e.g. «Творог 5%»; empty if unknown")
        String name,
        @JsonPropertyDescription("Brand as printed, or an empty string") String brand,
        @JsonPropertyDescription("kcal per 100 g, -1 if not printed") double kcal100,
        @JsonPropertyDescription("protein, g per 100 g, -1 if not printed") double protein100,
        @JsonPropertyDescription("fat, g per 100 g, -1 if not printed") double fat100,
        @JsonPropertyDescription("carbohydrates, g per 100 g, -1 if not printed") double carbs100,
        @JsonPropertyDescription("sugars, g per 100 g, -1 if not printed") double sugar100,
        @JsonPropertyDescription("fiber, g per 100 g, -1 if not printed") double fiber100,
        @JsonPropertyDescription("salt, g per 100 g, -1 if not printed") double salt100,
        @JsonPropertyDescription("One short sentence in Russian for the person, or an empty string") String comment) {}
