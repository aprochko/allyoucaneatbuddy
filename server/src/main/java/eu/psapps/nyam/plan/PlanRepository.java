package eu.psapps.nyam.plan;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class PlanRepository {

    /** One person's portion of a planned dish; {@code entryId} once it is in the diary. */
    public record Portion(UUID profileId, double grams, UUID entryId) {}

    /** A planned dish. Values per 100 g of the finished dish. */
    public record Item(UUID id, LocalDate day, String meal, String name, double kcal, double protein, double fat,
            double carbs, double sugar, double fiber, double salt, List<Portions.Ingredient> ingredients,
            double yieldGrams, String note, List<Portion> portions) {

        public double eatenGrams() {
            return portions.stream().mapToDouble(Portion::grams).sum();
        }
    }

    public record ShoppingItem(UUID id, String name, Double grams, boolean done) {}

    public record Job(UUID id, String status, String error, String comment) {}

    public record Prefs(String dislikes, String likes) {}

    private static final TypeReference<List<Portions.Ingredient>> INGREDIENTS = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public PlanRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    // --- planned dishes -----------------------------------------------------------------------------------------

    public UUID insert(UUID familyId, LocalDate day, String meal, PlanAi.Dish d, Map<UUID, Integer> portions,
            UUID by) {
        UUID id = jdbc.sql("""
                        INSERT INTO plan_items (family_id, day, meal, name, kcal, protein, fat, carbs, sugar, fiber,
                                                salt, ingredients, yield_grams, note, created_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?) RETURNING id""")
                .params(familyId, day, meal, cut(d.name(), 200), nz(d.kcal100()), nz(d.protein100()), nz(d.fat100()),
                        nz(d.carbs100()), nz(d.sugar100()), nz(d.fiber100()), nz(d.salt100()),
                        json.writeValueAsString(ingredients(d)), yieldOf(d), blankToNull(cut(d.why(), 300)), by)
                .query(UUID.class).single();
        portions.forEach((profile, grams) -> jdbc.sql("""
                        INSERT INTO plan_portions (item_id, profile_id, grams) VALUES (?, ?, ?)""")
                .params(id, profile, grams).update());
        return id;
    }

    static List<Portions.Ingredient> ingredients(PlanAi.Dish d) {
        List<Portions.Ingredient> out = new ArrayList<>();
        if (d.ingredients() != null) {
            for (var i : d.ingredients()) {
                if (i != null && i.name() != null && !i.name().isBlank() && i.grams() > 0) {
                    out.add(new Portions.Ingredient(cut(i.name().strip(), 100), Math.round(i.grams()),
                            uuid(i.fridge())));
                }
            }
        }
        return out;
    }

    private static UUID uuid(String s) {
        try {
            return s == null || s.isBlank() ? null : UUID.fromString(s.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static double yieldOf(PlanAi.Dish d) {
        double sum = ingredients(d).stream().mapToDouble(Portions.Ingredient::grams).sum();
        return d.yieldGrams() > 0 ? Math.round(d.yieldGrams()) : Math.max(1, sum);
    }

    public List<Item> items(UUID familyId, LocalDate from, LocalDate to) {
        var items = jdbc.sql("""
                        SELECT id, day, meal, name, kcal, protein, fat, carbs, sugar, fiber, salt,
                               ingredients::text AS ingredients, yield_grams, note
                        FROM plan_items WHERE family_id = ? AND day BETWEEN ? AND ? ORDER BY day, created_at""")
                .params(familyId, from, to).query(this::item).list();
        return withPortions(items);
    }

    public Optional<Item> item(UUID familyId, UUID id) {
        var items = jdbc.sql("""
                        SELECT id, day, meal, name, kcal, protein, fat, carbs, sugar, fiber, salt,
                               ingredients::text AS ingredients, yield_grams, note
                        FROM plan_items WHERE family_id = ? AND id = ?""")
                .params(familyId, id).query(this::item).list();
        return withPortions(items).stream().findFirst();
    }

    private List<Item> withPortions(List<Item> items) {
        if (items.isEmpty()) {
            return items;
        }
        Map<UUID, List<Portion>> by = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT pp.item_id, pp.profile_id, pp.grams, pp.entry_id FROM plan_portions pp
                        JOIN profiles p ON p.id = pp.profile_id
                        WHERE pp.item_id = ANY (?) ORDER BY p.created_at""")
                .param(items.stream().map(Item::id).toArray(UUID[]::new))
                .query((rs, i) -> {
                    by.computeIfAbsent(rs.getObject("item_id", UUID.class), k -> new ArrayList<>())
                            .add(new Portion(rs.getObject("profile_id", UUID.class), rs.getDouble("grams"),
                                    rs.getObject("entry_id", UUID.class)));
                    return null;
                }).list();
        return items.stream().map(it -> new Item(it.id(), it.day(), it.meal(), it.name(), it.kcal(), it.protein(),
                it.fat(), it.carbs(), it.sugar(), it.fiber(), it.salt(), it.ingredients(), it.yieldGrams(),
                it.note(), by.getOrDefault(it.id(), List.of()))).toList();
    }

    private Item item(ResultSet rs, int i) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getObject("day", LocalDate.class), rs.getString("meal"),
                rs.getString("name"), rs.getDouble("kcal"), rs.getDouble("protein"), rs.getDouble("fat"),
                rs.getDouble("carbs"), rs.getDouble("sugar"), rs.getDouble("fiber"), rs.getDouble("salt"),
                json.readValue(rs.getString("ingredients"), INGREDIENTS), rs.getDouble("yield_grams"),
                rs.getString("note"), List.of());
    }

    public void delete(UUID familyId, UUID id) {
        jdbc.sql("DELETE FROM plan_items WHERE family_id = ? AND id = ?").params(familyId, id).update();
    }

    /** Before a new week: the dishes of these days and meals that nobody has eaten yet. */
    public void clear(UUID familyId, LocalDate from, LocalDate to, List<String> meals) {
        jdbc.sql("""
                        DELETE FROM plan_items i WHERE family_id = ? AND day BETWEEN ? AND ? AND meal = ANY (?)
                          AND NOT EXISTS (SELECT 1 FROM plan_portions p WHERE p.item_id = i.id AND p.entry_id IS NOT NULL)""")
                .params(familyId, from, to, meals.toArray(String[]::new)).update();
    }

    public void setGrams(UUID itemId, UUID profileId, double grams) {
        jdbc.sql("UPDATE plan_portions SET grams = ? WHERE item_id = ? AND profile_id = ?")
                .params(grams, itemId, profileId).update();
    }

    public void eaten(UUID itemId, UUID profileId, UUID entryId) {
        jdbc.sql("UPDATE plan_portions SET entry_id = ? WHERE item_id = ? AND profile_id = ?")
                .params(entryId, itemId, profileId).update();
    }

    // --- shopping -----------------------------------------------------------------------------------------------

    public List<ShoppingItem> shopping(UUID familyId) {
        return jdbc.sql("""
                        SELECT id, name, grams, done FROM shopping_items WHERE family_id = ?
                        ORDER BY done, position, created_at""")
                .param(familyId)
                .query((rs, i) -> {
                    double g = rs.getDouble("grams");
                    Double grams = rs.wasNull() ? null : g;
                    return new ShoppingItem(rs.getObject("id", UUID.class), rs.getString("name"),
                            grams, rs.getBoolean("done"));
                }).list();
    }

    /** A new week's list replaces the old one. */
    public void replaceShopping(UUID familyId, List<Portions.Line> lines) {
        jdbc.sql("DELETE FROM shopping_items WHERE family_id = ?").param(familyId).update();
        int n = 0;
        for (var l : lines) {
            jdbc.sql("INSERT INTO shopping_items (family_id, name, grams, position) VALUES (?, ?, ?, ?)")
                    .params(familyId, l.name(), l.grams(), n++).update();
        }
    }

    public UUID addShopping(UUID familyId, String name, Double grams) {
        return jdbc.sql("""
                        INSERT INTO shopping_items (family_id, name, grams, position)
                        VALUES (?, ?, ?, (SELECT coalesce(max(position), 0) + 1 FROM shopping_items WHERE family_id = ?))
                        RETURNING id""")
                .params(familyId, name, grams, familyId).query(UUID.class).single();
    }

    public void setDone(UUID familyId, UUID id, boolean done) {
        jdbc.sql("UPDATE shopping_items SET done = ? WHERE family_id = ? AND id = ?").params(done, familyId, id)
                .update();
    }

    public void deleteShopping(UUID familyId, UUID id) {
        jdbc.sql("DELETE FROM shopping_items WHERE family_id = ? AND id = ?").params(familyId, id).update();
    }

    public void clearDone(UUID familyId) {
        jdbc.sql("DELETE FROM shopping_items WHERE family_id = ? AND done").param(familyId).update();
    }

    // --- the week's job -----------------------------------------------------------------------------------------

    public UUID startJob(UUID familyId, UUID by) {
        return jdbc.sql("INSERT INTO plan_jobs (family_id, status, created_by) VALUES (?, 'RUNNING', ?) RETURNING id")
                .params(familyId, by).query(UUID.class).single();
    }

    public void finishJob(UUID id, String error, String comment) {
        jdbc.sql("""
                        UPDATE plan_jobs SET status = ?, error = ?, comment = ?, finished_at = now() WHERE id = ?""")
                .params(error == null ? "DONE" : "FAILED", error, comment, id).update();
    }

    /** The family's latest job; one that runs longer than 15 minutes is taken as lost (a restart). */
    public Optional<Job> lastJob(UUID familyId) {
        return jdbc.sql("""
                        SELECT id, CASE WHEN status = 'RUNNING' AND created_at < now() - interval '15 minutes'
                                        THEN 'FAILED' ELSE status END AS status,
                               CASE WHEN status = 'RUNNING' AND created_at < now() - interval '15 minutes'
                                        THEN 'ai_failed' ELSE error END AS error, comment
                        FROM plan_jobs WHERE family_id = ? ORDER BY created_at DESC LIMIT 1""")
                .param(familyId)
                .query((rs, i) -> new Job(rs.getObject("id", UUID.class), rs.getString("status"),
                        rs.getString("error"), rs.getString("comment")))
                .optional();
    }

    // --- likes and dislikes -------------------------------------------------------------------------------------

    public Prefs prefs(UUID profileId) {
        return jdbc.sql("SELECT dislikes, likes FROM profiles WHERE id = ?").param(profileId)
                .query((rs, i) -> new Prefs(rs.getString("dislikes"), rs.getString("likes"))).optional()
                .orElse(new Prefs("", ""));
    }

    public void setPrefs(UUID profileId, Prefs p) {
        jdbc.sql("UPDATE profiles SET dislikes = ?, likes = ? WHERE id = ?")
                .params(p.dislikes(), p.likes(), profileId).update();
    }

    /** What the family ate most in the last weeks: names for the planner to lean on. */
    public List<String> frequent(UUID familyId, LocalDate since, int limit) {
        return jdbc.sql("""
                        SELECT i.name FROM meal_items i JOIN meal_entries e ON e.id = i.entry_id
                        JOIN profiles p ON p.id = e.profile_id
                        WHERE p.family_id = ? AND e.eaten_on >= ?
                        GROUP BY i.name ORDER BY count(*) DESC, i.name LIMIT ?""")
                .params(familyId, since, limit).query(String.class).list();
    }

    private static double nz(double v) {
        return Double.isNaN(v) || v < 0 ? 0 : Math.round(v * 100) / 100.0;
    }

    static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
