package eu.psapps.nyam.diary;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.profile.ProfileAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** "The usual": frequent foods of a meal, and repeating a meal of an earlier day. */
@RestController
public class QuickController {

    /** {@code grams}: the last portion. */
    public record Frequent(UUID foodId, String name, double grams, double kcal, int count, LocalDate lastOn) {}

    /** The latest earlier day with entries in that meal. */
    public record LastMeal(LocalDate day, String meal, double kcal, List<String> names) {}

    public record RepeatInput(@NotNull LocalDate fromDay, @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String meal,
            @NotNull LocalDate toDay, @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String toMeal) {}

    /** The new entries, for "undo". */
    public record Repeated(List<UUID> entryIds) {}

    private final JdbcClient jdbc;
    private final ProfileAccess access;
    private final MealSlotRepository slots;
    private final NyamProperties props;

    public QuickController(JdbcClient jdbc, ProfileAccess access, MealSlotRepository slots, NyamProperties props) {
        this.jdbc = jdbc;
        this.access = access;
        this.slots = slots;
        this.props = props;
    }

    /** Foods logged in that meal over 60 days, most often first, then most recent. */
    @GetMapping("/api/profiles/{id}/frequent")
    public List<Frequent> frequent(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestParam(required = false) String meal,
            @RequestParam(defaultValue = "12") int limit) {
        access.read(user, id);
        LocalDate since = LocalDate.now(props.zone()).minusDays(60);
        return jdbc.sql("""
                        SELECT DISTINCT ON (i.food_id) i.food_id, i.name, i.grams, i.kcal,
                               count(*) OVER (PARTITION BY i.food_id) AS n,
                               max(e.eaten_on) OVER (PARTITION BY i.food_id) AS last_on
                        FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id
                        WHERE e.profile_id = :p AND e.eaten_on >= :since AND i.food_id IS NOT NULL
                          AND (CAST(:meal AS text) IS NULL OR e.meal = :meal)
                        ORDER BY i.food_id, e.eaten_on DESC, e.eaten_at DESC""")
                .param("p", id).param("since", since).param("meal", meal)
                .query((rs, i) -> new Frequent(rs.getObject("food_id", UUID.class), rs.getString("name"),
                        rs.getDouble("grams"), rs.getDouble("kcal"), rs.getInt("n"),
                        rs.getObject("last_on", LocalDate.class)))
                .list().stream()
                .sorted(java.util.Comparator.comparingInt(Frequent::count).reversed()
                        .thenComparing(Frequent::lastOn, java.util.Comparator.reverseOrder()))
                .limit(Math.max(1, Math.min(limit, 30)))
                .toList();
    }

    @GetMapping("/api/profiles/{id}/last-meal")
    public ResponseEntity<LastMeal> lastMeal(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestParam String meal,
            @RequestParam LocalDate before) {
        access.read(user, id);
        LocalDate day = jdbc.sql("SELECT max(eaten_on) FROM meal_entries WHERE profile_id = ? AND meal = ? "
                        + "AND eaten_on < ? AND eaten_on >= ?")
                .params(id, meal, before, before.minusDays(14)).query(LocalDate.class).optional().orElse(null);
        if (day == null) {
            return ResponseEntity.noContent().build();
        }
        record Row(String name, double kcal) {}
        var rows = jdbc.sql("""
                        SELECT i.name, i.kcal FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id
                        WHERE e.profile_id = ? AND e.meal = ? AND e.eaten_on = ? ORDER BY e.eaten_at, i.position""")
                .params(id, meal, day).query((rs, i) -> new Row(rs.getString("name"), rs.getDouble("kcal"))).list();
        return ResponseEntity.ok(new LastMeal(day, meal, Math.round(rows.stream().mapToDouble(Row::kcal).sum()),
                rows.stream().map(Row::name).toList()));
    }

    /** Copies the entries of a meal of one day, with their snapshots, into a meal of another day. No photos. */
    @PostMapping("/api/profiles/{id}/repeat")
    @Transactional
    public Repeated repeat(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody RepeatInput in) {
        access.write(user, id);
        String to = in.toMeal() == null ? in.meal() : in.toMeal();
        if (!slots.all(id).containsKey(to)) {
            throw ApiException.bad("unknown_meal");
        }
        var sources = jdbc.sql("SELECT id, note FROM meal_entries WHERE profile_id = ? AND eaten_on = ? AND meal = ? "
                        + "ORDER BY eaten_at")
                .params(id, in.fromDay(), in.meal())
                .query((rs, i) -> new Object[] {rs.getObject("id", UUID.class), rs.getString("note")}).list();
        if (sources.isEmpty()) {
            throw ApiException.notFound();
        }
        var ids = new java.util.ArrayList<UUID>();
        for (Object[] s : sources) {
            UUID entry = jdbc.sql("""
                            INSERT INTO meal_entries (profile_id, eaten_on, eaten_at, meal, source, note, created_by)
                            VALUES (?, ?, ?, ?, 'MANUAL', ?, ?) RETURNING id""")
                    .params(id, in.toDay(), java.sql.Timestamp.from(Instant.now()), to, s[1], user.id())
                    .query(UUID.class).single();
            jdbc.sql("""
                            INSERT INTO meal_items (entry_id, position, food_id, name, grams, kcal, protein, fat, carbs,
                                                    sugar, fiber, salt, nutrients)
                            SELECT ?, position, food_id, name, grams, kcal, protein, fat, carbs, sugar, fiber, salt,
                                   nutrients
                            FROM meal_items WHERE entry_id = ?""")
                    .params(entry, s[0]).update();
            ids.add(entry);
        }
        return new Repeated(ids);
    }
}
