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

    public FoodController(FoodRepository foods) {
        this.foods = foods;
    }

    @GetMapping
    public List<Food> search(@RequestParam String q, @RequestParam(defaultValue = "20") int limit) {
        if (q.isBlank()) {
            return List.of();
        }
        return foods.search(q, Math.clamp(limit, 1, 50));
    }

    @GetMapping("/{id}")
    public Food get(@PathVariable UUID id) {
        return foods.findById(id).orElseThrow(ApiException::notFound);
    }

    @GetMapping("/barcode/{code}")
    public Food byBarcode(@PathVariable String code) {
        return foods.findByBarcode(code).orElseThrow(ApiException::notFound);
    }

    @PostMapping
    public Food create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody FoodInput in) {
        var food = new Food(null, "USER", in.name().strip(), blankToNull(in.brand()), blankToNull(in.barcode()),
                in.kcal(), in.protein(), in.fat(), in.carbs(), in.sugar(), in.fiber(), in.salt(),
                in.nutrients() == null ? Map.of() : in.nutrients());
        return get(foods.insert(food, user.id()));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
