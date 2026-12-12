package eu.psapps.nyam.food;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/foods")
public class FoodController {

    /** A food the family adds by hand (from a label): values per 100 g. */
    public record FoodInput(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 100) String brand,
            @Size(max = 32) String barcode,
            @DecimalMin("0") @DecimalMax("950") double kcal,
            @DecimalMin("0") @DecimalMax("100") double protein,
            @DecimalMin("0") @DecimalMax("100") double fat,
            @DecimalMin("0") @DecimalMax("100") double carbs,
            @DecimalMin("0") @DecimalMax("100") Double sugar,
            @DecimalMin("0") @DecimalMax("100") Double fiber,
            @DecimalMin("0") @DecimalMax("100") Double salt,
            Map<String, Double> nutrients) {}

    private final FoodRepository foods;
    private final OpenFoodFacts off;

    public FoodController(FoodRepository foods, OpenFoodFacts off) {
        this.foods = foods;
        this.off = off;
    }

    @GetMapping
    public List<Food> search(@AuthenticationPrincipal AuthUser user, @RequestParam String q, @RequestParam(defaultValue = "20") int limit) {
        if (q.isBlank()) {
            return List.of();
        }
        return foods.search(q, Math.clamp(limit, 1, 50), user.familyId());
    }

    @GetMapping("/{id}")
    public Food get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return foods.findById(id, user.familyId()).orElseThrow(ApiException::notFound);
    }

    /**
     * A scanned barcode: {@code food} when the family's database or Open Food Facts knows it (a product from there is
     * stored, so the next scan needs no network); else {@code hint}, the name it may have there without nutrition
     * facts, for the label form.
     */
    public record BarcodeView(Food food, Hint hint) {}

    public record Hint(String name, String brand) {}

    @GetMapping("/barcode/{code}")
    public BarcodeView byBarcode(@AuthenticationPrincipal AuthUser user, @PathVariable String code) {
        String c = code.strip();
        if (!c.matches("\\d{6,14}")) {
            throw ApiException.bad("bad_barcode");
        }
        var known = foods.findByBarcode(c, user.familyId());
        if (known.isPresent()) {
            return new BarcodeView(known.get(), null);
        }
        var product = off.find(c).orElse(null);
        if (product == null) {
            return new BarcodeView(null, null);
        }
        if (!product.complete() || product.kcal() > 950) {
            return new BarcodeView(null, product.name() == null && product.brand() == null ? null
                    : new Hint(product.name(), product.brand()));
        }
        try {
            return new BarcodeView(get(user, foods.insert(OpenFoodFacts.food(c, product), user)), null);
        } catch (DuplicateKeyException e) {
            return new BarcodeView(foods.findByBarcode(c, user.familyId()).orElseThrow(ApiException::notFound), null);
        }
    }

    @PostMapping
    public Food create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody FoodInput in) {
        var food = new Food(null, "USER", in.name().strip(), blankToNull(in.brand()), blankToNull(in.barcode()),
                in.kcal(), in.protein(), in.fat(), in.carbs(), in.sugar(), in.fiber(), in.salt(),
                in.nutrients() == null ? Map.of() : in.nutrients());
        return get(user, foods.insert(food, user));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
