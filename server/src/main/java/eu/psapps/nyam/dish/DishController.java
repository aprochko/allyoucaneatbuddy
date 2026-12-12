package eu.psapps.nyam.dish;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.food.Food;
import eu.psapps.nyam.food.FoodRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The family's own dishes: a recipe of foods and grams, stored as a USER food with values per 100 g. */
@RestController
public class DishController {

    public record Ingredient(@NotNull UUID foodId, String name,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("5000") double grams) {}

    /** {@code cookedGrams}: the dish's weight after cooking, when it differs from the sum of the ingredients. */
    public record DishInput(@NotBlank @Size(max = 200) String name,
            @NotNull @Size(min = 1, max = 40) List<@Valid Ingredient> ingredients,
            @DecimalMin("1") @DecimalMax("20000") Double cookedGrams,
            @NotNull @DecimalMin("1") @DecimalMax("5000") Double portionGrams) {}

    public record Dish(UUID id, String name, List<Ingredient> ingredients, Double cookedGrams, double portionGrams,
            Food food, boolean mine, Instant updatedAt) {}

    private static final TypeReference<List<Ingredient>> INGREDIENTS = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final FoodRepository foods;
    private final JsonMapper json;

    public DishController(JdbcClient jdbc, FoodRepository foods, JsonMapper json) {
        this.jdbc = jdbc;
        this.foods = foods;
        this.json = json;
    }

    @GetMapping("/api/dishes")
    public List<Dish> list(@AuthenticationPrincipal AuthUser user) {
        return jdbc.sql("""
                        SELECT d.food_id, d.ingredients::text AS ingredients, d.cooked_grams, d.portion_g,
                               d.created_by, d.updated_at
                        FROM dishes d JOIN foods f ON f.id = d.food_id WHERE f.family_id = ? ORDER BY lower(f.name)""")
                .param(user.familyId())
                .query((rs, i) -> new Row(rs.getObject("food_id", UUID.class), rs.getString("ingredients"),
                        nullableDouble(rs, "cooked_grams"), rs.getDouble("portion_g"),
                        rs.getObject("created_by", UUID.class), rs.getTimestamp("updated_at").toInstant()))
                .list().stream().map(r -> view(user, r)).toList();
    }

    @GetMapping("/api/dishes/{id}")
    public Dish get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return view(user, row(id));
    }

    @PostMapping("/api/dishes")
    @Transactional
    public Dish create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody DishInput in) {
        var parts = parts(in, user);
        UUID id = foods.insert(DishCalculator.per100(in.name().strip(), parts, in.cookedGrams()), user);
        jdbc.sql("INSERT INTO dishes (food_id, ingredients, cooked_grams, portion_g, created_by) "
                        + "VALUES (?, ?::jsonb, ?, ?, ?)")
                .params(id, json.writeValueAsString(named(in.ingredients(), parts)), in.cookedGrams(),
                        in.portionGrams(), user.id())
                .update();
        return get(user, id);
    }

    @PutMapping("/api/dishes/{id}")
    @Transactional
    public Dish update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody DishInput in) {
        checkOwner(user, row(id));
        var parts = parts(in, user);
        foods.update(id, DishCalculator.per100(in.name().strip(), parts, in.cookedGrams()));
        jdbc.sql("UPDATE dishes SET ingredients = ?::jsonb, cooked_grams = ?, portion_g = ?, updated_at = now() "
                        + "WHERE food_id = ?")
                .params(json.writeValueAsString(named(in.ingredients(), parts)), in.cookedGrams(), in.portionGrams(),
                        id)
                .update();
        return get(user, id);
    }

    /** The food goes too; eaten entries keep their snapshot. */
    @DeleteMapping("/api/dishes/{id}")
    @Transactional
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        checkOwner(user, row(id));
        foods.delete(id);
    }

    private record Row(UUID id, String ingredients, Double cookedGrams, double portionGrams, UUID createdBy,
            Instant updatedAt) {}

    private Row row(UUID id) {
        return jdbc.sql("SELECT food_id, ingredients::text AS ingredients, cooked_grams, portion_g, created_by, "
                        + "updated_at FROM dishes WHERE food_id = ?")
                .param(id)
                .query((rs, i) -> new Row(rs.getObject("food_id", UUID.class), rs.getString("ingredients"),
                        nullableDouble(rs, "cooked_grams"), rs.getDouble("portion_g"),
                        rs.getObject("created_by", UUID.class), rs.getTimestamp("updated_at").toInstant()))
                .optional().orElseThrow(ApiException::notFound);
    }

    private Dish view(AuthUser user, Row r) {
        Food food = foods.findById(r.id(), user.familyId()).orElseThrow(ApiException::notFound);
        return new Dish(r.id(), food.name(), json.readValue(r.ingredients(), INGREDIENTS), r.cookedGrams(),
                r.portionGrams(), food, user.isAdmin() || user.id().equals(r.createdBy()), r.updatedAt());
    }

    private static Double nullableDouble(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        double v = rs.getDouble(column);
        return rs.wasNull() ? null : v;
    }

    private void checkOwner(AuthUser user, Row r) {
        foods.findById(r.id(), user.familyId()).orElseThrow(ApiException::notFound);
        if (!user.isAdmin() && !user.id().equals(r.createdBy())) {
            throw ApiException.forbidden();
        }
    }

    private List<DishCalculator.Part> parts(DishInput in, AuthUser user) {
        var ids = in.ingredients().stream().map(Ingredient::foodId).collect(Collectors.toSet());
        Map<UUID, Food> byId = foods.findAll(ids, user.familyId()).stream().collect(Collectors.toMap(Food::id, Function.identity()));
        if (byId.size() != ids.size()) {
            throw ApiException.bad("unknown_food");
        }
        if (in.ingredients().stream().anyMatch(i -> isDish(i.foodId()))) {
            throw ApiException.bad("dish_in_dish");
        }
        return in.ingredients().stream().map(i -> new DishCalculator.Part(byId.get(i.foodId()), i.grams())).toList();
    }

    private boolean isDish(UUID foodId) {
        return jdbc.sql("SELECT 1 FROM dishes WHERE food_id = ?").param(foodId).query(Integer.class).optional()
                .isPresent();
    }

    private static List<Ingredient> named(List<Ingredient> in, List<DishCalculator.Part> parts) {
        return java.util.stream.IntStream.range(0, in.size())
                .mapToObj(i -> new Ingredient(in.get(i).foodId(), parts.get(i).food().name(), in.get(i).grams()))
                .toList();
    }
}
