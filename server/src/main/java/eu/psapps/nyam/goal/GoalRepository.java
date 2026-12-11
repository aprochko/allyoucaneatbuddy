package eu.psapps.nyam.goal;

import eu.psapps.nyam.nutrition.Focus;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Pace;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class GoalRepository {

    private static final String COLUMNS = "id, profile_id, started_on, goal, pace, target_weight_kg, focus, note";

    private final JdbcClient jdbc;

    public GoalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static GoalPeriod map(ResultSet rs, int i) throws SQLException {
        BigDecimal target = rs.getBigDecimal("target_weight_kg");
        return new GoalPeriod(rs.getObject("id", UUID.class), rs.getObject("profile_id", UUID.class),
                rs.getObject("started_on", LocalDate.class), Goal.valueOf(rs.getString("goal")),
                Pace.valueOf(rs.getString("pace")), target == null ? null : target.doubleValue(),
                focus(rs.getArray("focus")), rs.getString("note"));
    }

    private static Set<Focus> focus(Array array) throws SQLException {
        Set<Focus> set = EnumSet.noneOf(Focus.class);
        if (array != null) {
            for (Object o : (Object[]) array.getArray()) {
                try {
                    set.add(Focus.valueOf((String) o));
                } catch (IllegalArgumentException ignored) {
                    // a value a newer version wrote
                }
            }
        }
        return set;
    }

    /** Newest first. */
    public List<GoalPeriod> findAll(UUID profileId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM goal_periods WHERE profile_id = ? ORDER BY started_on DESC")
                .param(profileId).query(GoalRepository::map).list();
    }

    /** The answer in force on {@code day}; before the first answer, the first one. */
    public Optional<GoalPeriod> activeOn(UUID profileId, LocalDate day) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM goal_periods WHERE profile_id = ? "
                        + "ORDER BY (started_on <= ?) DESC, CASE WHEN started_on <= ? THEN started_on END DESC, "
                        + "started_on LIMIT 1")
                .params(profileId, day, day).query(GoalRepository::map).optional();
    }

    /** A new answer starts on {@code from}; a second answer on the same day replaces the first. */
    public void save(UUID profileId, LocalDate from, Goal goal, Pace pace, Double targetWeightKg, Set<Focus> focus,
            String note, UUID by) {
        String[] f = focus.stream().map(Enum::name).sorted().toArray(String[]::new);
        jdbc.sql("""
                        INSERT INTO goal_periods (profile_id, started_on, goal, pace, target_weight_kg, focus, note,
                                                  created_by)
                        VALUES (?, ?, ?, ?, ?, ?::text[], ?, ?)
                        ON CONFLICT (profile_id, started_on) DO UPDATE SET goal = excluded.goal, pace = excluded.pace,
                            target_weight_kg = excluded.target_weight_kg, focus = excluded.focus, note = excluded.note,
                            created_by = excluded.created_by, created_at = now()""")
                .params(profileId, from, goal.name(), pace.name(), targetWeightKg, "{" + String.join(",", f) + "}",
                        note, by)
                .update();
        jdbc.sql("UPDATE profiles SET goal = ?, updated_at = now() WHERE id = ?").params(goal.name(), profileId)
                .update();
    }

    public void delete(UUID id) {
        jdbc.sql("DELETE FROM goal_periods WHERE id = ?").param(id).update();
    }

    /** Days with food logged between two dates (inclusive) and their average sums. */
    public record Intake(int days, double kcal, double protein, double fiber, double sugar, double salt) {}

    public Intake intake(UUID profileId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                        SELECT count(*) AS days, coalesce(avg(k), 0) AS kcal, coalesce(avg(p), 0) AS protein,
                               coalesce(avg(f), 0) AS fiber, coalesce(avg(s), 0) AS sugar, coalesce(avg(sa), 0) AS salt
                        FROM (SELECT e.eaten_on, sum(i.kcal) k, sum(i.protein) p, sum(coalesce(i.fiber, 0)) f,
                                     sum(coalesce(i.sugar, 0)) s, sum(coalesce(i.salt, 0)) sa
                              FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id
                              WHERE e.profile_id = ? AND e.eaten_on BETWEEN ? AND ?
                              GROUP BY e.eaten_on) d""")
                .params(profileId, from, to)
                .query((rs, i) -> new Intake(rs.getInt("days"), rs.getDouble("kcal"), rs.getDouble("protein"),
                        rs.getDouble("fiber"), rs.getDouble("sugar"), rs.getDouble("salt")))
                .single();
    }

    /** The last weight measured on or before {@code day}, else the first one after it. */
    public Optional<Double> weightAround(UUID profileId, LocalDate day) {
        return jdbc.sql("""
                        SELECT weight_kg FROM body_measurements WHERE profile_id = ? AND weight_kg IS NOT NULL
                        ORDER BY (measured_on <= ?) DESC, abs(measured_on - ?::date) LIMIT 1""")
                .params(profileId, day, day).query(Double.class).optional();
    }

    public void recordWeight(UUID profileId, LocalDate day, double weightKg) {
        jdbc.sql("""
                        INSERT INTO body_measurements (profile_id, measured_on, weight_kg) VALUES (?, ?, ?)
                        ON CONFLICT (profile_id, measured_on) DO UPDATE SET weight_kg = excluded.weight_kg""")
                .params(profileId, day, weightKg).update();
    }
}
