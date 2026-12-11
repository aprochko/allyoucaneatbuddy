package eu.psapps.nyam.diary;

import java.sql.Timestamp;
import java.time.Instant;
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
public class DiaryRepository {

    public record Item(UUID id, UUID foodId, String name, double grams, Amounts amounts) {}

    public record Entry(UUID id, UUID profileId, LocalDate day, Instant eatenAt, MealType meal, EntrySource source,
            String note, List<Item> items) {}

    private static final TypeReference<Map<String, Double>> MAP = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public DiaryRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public UUID insertEntry(UUID profileId, LocalDate day, Instant eatenAt, MealType meal, EntrySource source,
            String note, UUID createdBy) {
        return jdbc.sql("""
                        INSERT INTO meal_entries (profile_id, eaten_on, eaten_at, meal, source, note, created_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(profileId, day, Timestamp.from(eatenAt), meal.name(), source.name(), note, createdBy)
                .query(UUID.class).single();
    }

    public void insertItem(UUID entryId, int position, UUID foodId, String name, double grams, Amounts a) {
        jdbc.sql("""
                        INSERT INTO meal_items (entry_id, position, food_id, name, grams, kcal, protein, fat, carbs,
                                                sugar, fiber, salt, nutrients)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)""")
                .params(entryId, position, foodId, name, grams, a.kcal(), a.protein(), a.fat(), a.carbs(), a.sugar(),
                        a.fiber(), a.salt(), json.writeValueAsString(a.nutrients()))
                .update();
    }

    public Optional<UUID> profileOfEntry(UUID entryId) {
        return jdbc.sql("SELECT profile_id FROM meal_entries WHERE id = ?").param(entryId).query(UUID.class).optional();
    }

    public void deleteEntry(UUID entryId) {
        jdbc.sql("DELETE FROM meal_entries WHERE id = ?").param(entryId).update();
    }

    public Optional<Item> findItem(UUID entryId, UUID itemId) {
        return jdbc.sql("""
                        SELECT id, food_id, name, grams, kcal, protein, fat, carbs, sugar, fiber, salt,
                               nutrients::text AS nutrients
                        FROM meal_items WHERE entry_id = ? AND id = ?""")
                .params(entryId, itemId).query((rs, i) -> item(rs)).optional();
    }

    public void updateItem(UUID itemId, double grams, Amounts a) {
        jdbc.sql("""
                        UPDATE meal_items SET grams = ?, kcal = ?, protein = ?, fat = ?, carbs = ?, sugar = ?,
                               fiber = ?, salt = ?, nutrients = ?::jsonb WHERE id = ?""")
                .params(grams, a.kcal(), a.protein(), a.fat(), a.carbs(), a.sugar(), a.fiber(), a.salt(),
                        json.writeValueAsString(a.nutrients()), itemId)
                .update();
    }

    public List<Entry> day(UUID profileId, LocalDate day) {
        Map<UUID, Entry> entries = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT e.id, e.profile_id, e.eaten_on, e.eaten_at, e.meal, e.source, e.note
                        FROM meal_entries e WHERE e.profile_id = ? AND e.eaten_on = ? ORDER BY e.eaten_at, e.created_at""")
                .params(profileId, day)
                .query((rs, i) -> new Entry(rs.getObject("id", UUID.class), rs.getObject("profile_id", UUID.class),
                        rs.getObject("eaten_on", LocalDate.class), rs.getTimestamp("eaten_at").toInstant(),
                        MealType.valueOf(rs.getString("meal")), EntrySource.valueOf(rs.getString("source")),
                        rs.getString("note"), new ArrayList<>()))
                .list().forEach(e -> entries.put(e.id(), e));
        if (entries.isEmpty()) {
            return List.of();
        }
        jdbc.sql("""
                        SELECT i.entry_id, i.id, i.food_id, i.name, i.grams, i.kcal, i.protein, i.fat, i.carbs,
                               i.sugar, i.fiber, i.salt, i.nutrients::text AS nutrients
                        FROM meal_items i JOIN meal_entries e ON e.id = i.entry_id
                        WHERE e.profile_id = ? AND e.eaten_on = ? ORDER BY i.position""")
                .params(profileId, day)
                .query((rs, i) -> Map.entry(rs.getObject("entry_id", UUID.class), item(rs)))
                .list().forEach(row -> entries.get(row.getKey()).items().add(row.getValue()));
        return List.copyOf(entries.values());
    }

    private Item item(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getObject("food_id", UUID.class), rs.getString("name"),
                rs.getDouble("grams"), new Amounts(rs.getDouble("kcal"), rs.getDouble("protein"), rs.getDouble("fat"),
                        rs.getDouble("carbs"), rs.getDouble("sugar"), rs.getDouble("fiber"), rs.getDouble("salt"),
                        json.readValue(rs.getString("nutrients"), MAP)));
    }
}
