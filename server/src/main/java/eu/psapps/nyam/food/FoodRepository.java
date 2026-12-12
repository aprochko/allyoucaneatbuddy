package eu.psapps.nyam.food;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class FoodRepository {

    private static final String COLUMNS =
            "id, source, name, brand, barcode, kcal, protein, fat, carbs, sugar, fiber, salt, nutrients::text AS nutrients";
    private static final TypeReference<Map<String, Double>> MAP = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public FoodRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private Food map(ResultSet rs, int i) throws SQLException {
        return new Food(rs.getObject("id", UUID.class), rs.getString("source"), rs.getString("name"),
                rs.getString("brand"), rs.getString("barcode"), rs.getDouble("kcal"), rs.getDouble("protein"),
                rs.getDouble("fat"), rs.getDouble("carbs"), nullable(rs, "sugar"), nullable(rs, "fiber"),
                nullable(rs, "salt"), json.readValue(rs.getString("nutrients"), MAP));
    }

    static Double nullable(ResultSet rs, String column) throws SQLException {
        double v = rs.getDouble(column);
        return rs.wasNull() ? null : v;
    }

    public Optional<Food> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE id = ?").param(id).query(this::map).optional();
    }

    /** Foods a family sees: the shared base and its own. */
    private static final String VISIBLE = " (family_id IS NULL OR family_id = ?) ";

    public Optional<Food> findById(UUID id, UUID familyId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE id = ? AND" + VISIBLE).params(id, familyId)
                .query(this::map).optional();
    }

    public Optional<Food> findByBarcode(String barcode, UUID familyId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE barcode = ? AND" + VISIBLE
                        + "ORDER BY (source = 'USER') DESC, name LIMIT 1").params(barcode, familyId)
                .query(this::map).optional();
    }

    /**
     * Fuzzy search by name (pg_trgm word similarity, so typos match too): substring matches first, then similar spellings. The family's own foods come
     * before reference ones at the same rank.
     */
    public List<Food> search(String query, int limit, UUID familyId) {
        String q = query.strip().toLowerCase();
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM foods
                        WHERE (lower(name) LIKE '%' || ? || '%' OR word_similarity(?, lower(name)) > 0.35)
                          AND (family_id IS NULL OR family_id = ?)
                        ORDER BY (lower(name) LIKE ? || '%') DESC, (lower(name) LIKE '%' || ? || '%') DESC,
                                 word_similarity(?, lower(name)) DESC, (source = 'USER') DESC, length(name)
                        LIMIT ?""")
                .params(q, q, familyId, q, q, q, limit)
                .query(this::map).list();
    }

    /**
     * The database food that most likely is what a recognizer named, if it is close enough to trust: the family's own
     * and starter foods before others at equal similarity.
     */
    public Optional<Food> bestMatch(String name, double minSimilarity, UUID familyId) {
        String q = name.strip().toLowerCase();
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM foods
                        WHERE similarity(?, lower(name)) >= ? AND (family_id IS NULL OR family_id = ?)
                        ORDER BY similarity(?, lower(name)) DESC, (source IN ('USER', 'BASE')) DESC, length(name)
                        LIMIT 1""")
                .params(q, minSimilarity, familyId, q).query(this::map).optional();
    }

    /** An earlier AI estimate under the same name, to reuse instead of adding a duplicate. */
    public Optional<Food> findAiByName(String name) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE source = 'AI' AND lower(name) = lower(?) LIMIT 1")
                .param(name.strip()).query(this::map).optional();
    }

    /** A family's own foods ({@code USER}) are seen only by that family; the rest join the shared base. */
    public UUID insert(Food f, eu.psapps.nyam.auth.AuthUser by) {
        return jdbc.sql("""
                        INSERT INTO foods (source, name, brand, barcode, kcal, protein, fat, carbs, sugar, fiber, salt,
                                           nutrients, created_by, family_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?) RETURNING id""")
                .params(f.source(), f.name(), f.brand(), f.barcode(), f.kcal(), f.protein(), f.fat(), f.carbs(),
                        f.sugar(), f.fiber(), f.salt(), json.writeValueAsString(f.nutrients()), by.id(),
                        "USER".equals(f.source()) ? by.familyId() : null)
                .query(UUID.class).single();
    }

    /** Replaces a food's name and values (a dish after its recipe changed). */
    public void update(UUID id, Food f) {
        jdbc.sql("""
                        UPDATE foods SET name = ?, kcal = ?, protein = ?, fat = ?, carbs = ?, sugar = ?, fiber = ?,
                                         salt = ?, nutrients = ?::jsonb
                        WHERE id = ?""")
                .params(f.name(), f.kcal(), f.protein(), f.fat(), f.carbs(), f.sugar(), f.fiber(), f.salt(),
                        json.writeValueAsString(f.nutrients()), id)
                .update();
    }

    public List<Food> findAll(java.util.Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE id IN (:ids)").param("ids", ids).query(this::map)
                .list();
    }

    /** Those of the ids the family sees. */
    public List<Food> findAll(java.util.Collection<UUID> ids, UUID familyId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE id IN (:ids) AND (family_id IS NULL OR family_id = :f)")
                .param("ids", ids).param("f", familyId).query(this::map).list();
    }

    public void delete(UUID id) {
        jdbc.sql("DELETE FROM foods WHERE id = ?").param(id).update();
    }
}
