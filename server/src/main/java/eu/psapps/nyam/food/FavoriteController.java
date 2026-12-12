package eu.psapps.nyam.food;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.profile.ProfileAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A person's starred foods with their usual portion. */
@RestController
public class FavoriteController {

    public record Favorite(Food food, double grams, boolean dish) {}

    public record FavoriteInput(@DecimalMin(value = "0", inclusive = false) @DecimalMax("5000") double grams) {}

    private final JdbcClient jdbc;
    private final FoodRepository foods;
    private final ProfileAccess access;

    public FavoriteController(JdbcClient jdbc, FoodRepository foods, ProfileAccess access) {
        this.jdbc = jdbc;
        this.foods = foods;
        this.access = access;
    }

    @GetMapping("/api/profiles/{id}/favorites")
    public List<Favorite> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        access.read(user, id);
        record Row(UUID foodId, double grams, boolean dish) {}
        var rows = jdbc.sql("""
                        SELECT f.food_id, f.grams, d.food_id IS NOT NULL AS dish
                        FROM favorites f JOIN foods x ON x.id = f.food_id LEFT JOIN dishes d ON d.food_id = f.food_id
                        WHERE f.profile_id = ? ORDER BY lower(x.name)""")
                .param(id)
                .query((rs, i) -> new Row(rs.getObject("food_id", UUID.class), rs.getDouble("grams"),
                        rs.getBoolean("dish")))
                .list();
        var byId = foods.findAll(rows.stream().map(Row::foodId).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(Food::id, f -> f));
        return rows.stream().filter(r -> byId.containsKey(r.foodId()))
                .map(r -> new Favorite(byId.get(r.foodId()), r.grams(), r.dish())).toList();
    }

    @PutMapping("/api/profiles/{id}/favorites/{foodId}")
    public List<Favorite> put(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID foodId, @Valid @RequestBody FavoriteInput in) {
        access.write(user, id);
        foods.findById(foodId, user.familyId()).orElseThrow(ApiException::notFound);
        jdbc.sql("""
                        INSERT INTO favorites (profile_id, food_id, grams) VALUES (?, ?, ?)
                        ON CONFLICT (profile_id, food_id) DO UPDATE SET grams = EXCLUDED.grams""")
                .params(id, foodId, in.grams()).update();
        return list(user, id);
    }

    @DeleteMapping("/api/profiles/{id}/favorites/{foodId}")
    public List<Favorite> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID foodId) {
        access.write(user, id);
        jdbc.sql("DELETE FROM favorites WHERE profile_id = ? AND food_id = ?").params(id, foodId).update();
        return list(user, id);
    }
}
