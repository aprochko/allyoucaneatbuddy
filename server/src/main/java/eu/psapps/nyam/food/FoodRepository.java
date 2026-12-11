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

    public Optional<Food> findByBarcode(String barcode) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM foods WHERE barcode = ? LIMIT 1").param(barcode)
                .query(this::map).optional();
    }

    /**
     * Fuzzy search by name (pg_trgm word similarity, so typos match too): substring matches first, then similar spellings. The family's own foods come
     * before reference ones at the same rank.
     */
    public List<Food> search(String query, int limit) {
        String q = query.strip().toLowerCase();
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM foods
                        WHERE lower(name) LIKE '%' || ? || '%' OR word_similarity(?, lower(name)) > 0.35
                        ORDER BY (lower(name) LIKE ? || '%') DESC, (lower(name) LIKE '%' || ? || '%') DESC,
                                 word_similarity(?, lower(name)) DESC, (source = 'USER') DESC, length(name)
                        LIMIT ?""")
                .params(q, q, q, q, q, limit)
                .query(this::map).list();
    }

    public UUID insert(Food f, UUID createdBy) {
        return jdbc.sql("""
                        INSERT INTO foods (source, name, brand, barcode, kcal, protein, fat, carbs, sugar, fiber, salt,
                                           nutrients, created_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?) RETURNING id""")
                .params(f.source(), f.name(), f.brand(), f.barcode(), f.kcal(), f.protein(), f.fat(), f.carbs(),
                        f.sugar(), f.fiber(), f.salt(), json.writeValueAsString(f.nutrients()), createdBy)
                .query(UUID.class).single();
    }
}
