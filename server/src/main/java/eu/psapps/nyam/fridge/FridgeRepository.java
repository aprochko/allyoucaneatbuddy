package eu.psapps.nyam.fridge;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class FridgeRepository {

    /** A dish idea from what is in the fridge. */
    public record Idea(String name, String why) {}

    private static final TypeReference<List<Idea>> IDEAS = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public FridgeRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Soonest to spoil first, then by name. */
    public List<Fridge.Item> items(UUID familyId) {
        return jdbc.sql("""
                        SELECT id, name, qty, unit, grams_per_unit, expires, approx FROM fridge_items
                        WHERE family_id = ? ORDER BY expires NULLS LAST, lower(name)""")
                .param(familyId).query(this::item).list();
    }

    public Optional<Fridge.Item> item(UUID familyId, UUID id) {
        return jdbc.sql("""
                        SELECT id, name, qty, unit, grams_per_unit, expires, approx FROM fridge_items
                        WHERE family_id = ? AND id = ?""")
                .params(familyId, id).query(this::item).optional();
    }

    private Fridge.Item item(ResultSet rs, int i) throws SQLException {
        return new Fridge.Item(rs.getObject("id", UUID.class), rs.getString("name"), number(rs, "qty"),
                Fridge.Unit.valueOf(rs.getString("unit")), number(rs, "grams_per_unit"),
                rs.getObject("expires", LocalDate.class), rs.getBoolean("approx"));
    }

    private static Double number(ResultSet rs, String column) throws SQLException {
        double v = rs.getDouble(column);
        return rs.wasNull() ? null : v;
    }

    public UUID insert(UUID familyId, String name, Double qty, Fridge.Unit unit, Double gramsPerUnit,
            LocalDate expires, boolean approx) {
        return jdbc.sql("""
                        INSERT INTO fridge_items (family_id, name, qty, unit, grams_per_unit, expires, approx)
                        VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(familyId, cut(name), qty, unit.name(), gramsPerUnit, expires, approx)
                .query(UUID.class).single();
    }

    public void update(UUID familyId, UUID id, String name, Double qty, Fridge.Unit unit, Double gramsPerUnit,
            LocalDate expires, boolean approx) {
        jdbc.sql("""
                        UPDATE fridge_items SET name = ?, qty = ?, unit = ?, grams_per_unit = ?, expires = ?,
                               approx = ?, updated_at = now()
                        WHERE family_id = ? AND id = ?""")
                .params(cut(name), qty, unit.name(), gramsPerUnit, expires, approx, familyId, id).update();
    }

    public void setQty(UUID id, double qty) {
        jdbc.sql("UPDATE fridge_items SET qty = ?, updated_at = now() WHERE id = ?").params(qty, id).update();
    }

    public void delete(UUID familyId, UUID id) {
        jdbc.sql("DELETE FROM fridge_items WHERE family_id = ? AND id = ?").params(familyId, id).update();
    }

    public Optional<List<Idea>> ideas(UUID familyId, String version) {
        return jdbc.sql("SELECT ideas::text FROM fridge_ideas WHERE family_id = ? AND version = ?")
                .params(familyId, version).query(String.class).optional()
                .map(s -> json.readValue(s, IDEAS));
    }

    public void saveIdeas(UUID familyId, String version, List<Idea> ideas) {
        jdbc.sql("""
                        INSERT INTO fridge_ideas (family_id, version, ideas) VALUES (?, ?, ?::jsonb)
                        ON CONFLICT (family_id) DO UPDATE SET version = EXCLUDED.version, ideas = EXCLUDED.ideas,
                                                              made_at = now()""")
                .params(familyId, version, json.writeValueAsString(ideas)).update();
    }

    private static String cut(String s) {
        String t = s.strip();
        return t.length() <= 100 ? t : t.substring(0, 100);
    }
}
