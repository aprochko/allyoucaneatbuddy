package eu.psapps.nyam.food;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Packaged foods by barcode from Open Food Facts (openfoodfacts.org, data under the ODbL: the app names the source).
 * Read-only, one product per request, as their API asks of apps; nothing about the family is sent.
 */
@Service
public class OpenFoodFacts {

    private static final Logger log = LoggerFactory.getLogger(OpenFoodFacts.class);
    private static final String FIELDS = "code,product_name,product_name_ru,product_name_de,product_name_en,"
            + "generic_name_ru,brands,nutriments";

    /** What the database knows of a product: values per 100 g, or only a name when it has no nutrition facts. */
    public record Product(String name, String brand, Double kcal, Double protein, Double fat, Double carbs,
            Double sugar, Double fiber, Double salt, Double caffeineMg) {

        public boolean complete() {
            return name != null && kcal != null && protein != null && fat != null && carbs != null;
        }
    }

    private final String base;
    private final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public OpenFoodFacts(@Value("${nyam.off.url:https://world.openfoodfacts.org}") String base, JsonMapper json) {
        this.base = base.replaceAll("/+$", "");
        this.json = json;
    }

    /** Empty when the code is unknown there or the service does not answer. */
    public Optional<Product> find(String barcode) {
        try {
            var request = HttpRequest.newBuilder(URI.create(base + "/api/v2/product/" + barcode + "?fields=" + FIELDS))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "nyam/0.1 (family food diary)")
                    .header("Accept", "application/json")
                    .GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                return Optional.empty();
            }
            if (response.statusCode() != 200) {
                log.warn("Open Food Facts answered {} for {}", response.statusCode(), barcode);
                return Optional.empty();
            }
            return parse(json.readTree(response.body()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Open Food Facts unreachable: {}", e.toString());
            return Optional.empty();
        }
    }

    static Optional<Product> parse(JsonNode root) {
        if (root.path("status").asInt(0) != 1 || !root.has("product")) {
            return Optional.empty();
        }
        JsonNode p = root.path("product");
        String name = first(p, "product_name_ru", "product_name", "generic_name_ru", "product_name_de",
                "product_name_en");
        String brand = text(p, "brands");
        if (brand != null) {
            brand = brand.split(",")[0].strip();
        }
        JsonNode n = p.path("nutriments");
        Double kcal = number(n, "energy-kcal_100g");
        if (kcal == null) {
            Double kj = number(n, "energy-kj_100g");
            if (kj == null && "kJ".equalsIgnoreCase(text(n, "energy_unit"))) {
                kj = number(n, "energy_100g");
            }
            if (kj != null) {
                kcal = Math.round(kj / 4.184 * 10) / 10.0;
            }
        }
        Double salt = number(n, "salt_100g");
        if (salt == null) {
            Double sodium = number(n, "sodium_100g");
            salt = sodium == null ? null : Math.round(sodium * 2.5 * 100) / 100.0;
        }
        return Optional.of(new Product(name, brand, kcal, number(n, "proteins_100g"), number(n, "fat_100g"),
                number(n, "carbohydrates_100g"), number(n, "sugars_100g"), number(n, "fiber_100g"), salt,
                caffeine(n)));
    }

    /** The values a food stores, from a complete product. */
    static Food food(String barcode, Product p) {
        return new Food(null, "OFF", p.name(), p.brand(), barcode, p.kcal(), p.protein(), p.fat(), p.carbs(),
                p.sugar(), p.fiber(), p.salt(),
                p.caffeineMg() == null ? Map.of() : Map.of(eu.psapps.nyam.nutrition.Nutrients.CAFFEINE, p.caffeineMg()));
    }

    /** OFF keeps caffeine in grams per 100 g, sometimes in mg with caffeine_unit. */
    static Double caffeine(JsonNode n) {
        Double v = number(n, "caffeine_100g");
        if (v == null || v <= 0) {
            return null;
        }
        double mg = "mg".equalsIgnoreCase(text(n, "caffeine_unit")) && v > 1 ? v : v * 1000;
        return mg > 1000 ? null : Math.round(mg * 10) / 10.0;
    }

    private static String first(JsonNode node, String... fields) {
        for (String f : fields) {
            String v = text(node, f);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        String s = v.asString().strip();
        return s.isEmpty() ? null : s;
    }

    private static Double number(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isNumber()) {
            double d = v.asDouble();
            return d < 0 || Double.isNaN(d) ? null : d;
        }
        try {
            double d = Double.parseDouble(v.asString().replace(',', '.'));
            return d < 0 ? null : d;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
