package eu.psapps.nyam.stats;

import eu.psapps.nyam.stats.StatsCalculator.DayRow;
import eu.psapps.nyam.stats.StatsCalculator.ItemRow;
import eu.psapps.nyam.stats.StatsCalculator.MealRow;
import eu.psapps.nyam.stats.StatsView.Weight;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Sums over the diary. A local time is only known for entries logged on their own day: one added later for a past
 * day carries the time it was logged, which says nothing about when it was eaten.
 */
@Repository
public class StatsRepository {

    private final JdbcClient jdbc;

    public StatsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static final String LOCAL = "(e.eaten_at AT TIME ZONE :zone)";
    private static final String SAME_DAY = LOCAL + "::date = e.eaten_on";

    public List<DayRow> days(UUID profileId, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbc.sql("SELECT e.eaten_on, sum(i.kcal) k, sum(i.protein) p, sum(i.fat) f, sum(i.carbs) c, "
                        + "sum(coalesce(i.fiber, 0)) fi, sum(coalesce(i.sugar, 0)) s, sum(coalesce(i.salt, 0)) sa, "
                        + "min(" + LOCAL + "::time) FILTER (WHERE " + SAME_DAY + ") first_at, "
                        + "max(" + LOCAL + "::time) FILTER (WHERE " + SAME_DAY + ") last_at, "
                        + "coalesce(sum(i.kcal) FILTER (WHERE " + SAME_DAY + " AND " + LOCAL
                        + "::time >= '21:00'), 0) late "
                        + "FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id "
                        + "WHERE e.profile_id = :p AND e.eaten_on BETWEEN :from AND :to GROUP BY e.eaten_on "
                        + "ORDER BY e.eaten_on")
                .param("zone", zone.getId()).param("p", profileId).param("from", from).param("to", to)
                .query((rs, i) -> new DayRow(rs.getObject("eaten_on", LocalDate.class), rs.getDouble("k"),
                        rs.getDouble("p"), rs.getDouble("f"), rs.getDouble("c"), rs.getDouble("fi"),
                        rs.getDouble("s"), rs.getDouble("sa"), time(rs.getTime("first_at")),
                        time(rs.getTime("last_at")), rs.getDouble("late")))
                .list();
    }

    public List<MealRow> meals(UUID profileId, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbc.sql("SELECT e.eaten_on, e.meal, sum(i.kcal) k, sum(i.protein) p, sum(coalesce(i.fiber, 0)) fi, "
                        + "sum(coalesce(i.sugar, 0)) s, min(" + LOCAL + "::time) FILTER (WHERE " + SAME_DAY
                        + ") first_at FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id "
                        + "WHERE e.profile_id = :p AND e.eaten_on BETWEEN :from AND :to GROUP BY e.eaten_on, e.meal")
                .param("zone", zone.getId()).param("p", profileId).param("from", from).param("to", to)
                .query((rs, i) -> new MealRow(rs.getObject("eaten_on", LocalDate.class), rs.getString("meal"),
                        rs.getDouble("k"), rs.getDouble("p"), rs.getDouble("fi"), rs.getDouble("s"),
                        time(rs.getTime("first_at"))))
                .list();
    }

    /** Items summed by name over the window. */
    public List<ItemRow> items(UUID profileId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                        SELECT min(i.name) name, sum(i.kcal) k, sum(coalesce(i.sugar, 0)) s,
                               sum(coalesce(i.fiber, 0)) fi, sum(i.protein) p
                        FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id
                        WHERE e.profile_id = ? AND e.eaten_on BETWEEN ? AND ?
                        GROUP BY lower(i.name)""")
                .params(profileId, from, to)
                .query((rs, i) -> new ItemRow(rs.getString("name"), rs.getDouble("k"), rs.getDouble("s"),
                        rs.getDouble("fi"), rs.getDouble("p")))
                .list();
    }

    public NavigableSet<LocalDate> loggedDates(UUID profileId, LocalDate to) {
        return new TreeSet<>(jdbc.sql("SELECT DISTINCT eaten_on FROM meal_entries WHERE profile_id = ? AND eaten_on <= ?")
                .params(profileId, to).query(LocalDate.class).list());
    }

    public Map<LocalDate, Integer> water(UUID profileId, LocalDate from, LocalDate to) {
        Map<LocalDate, Integer> out = new LinkedHashMap<>();
        jdbc.sql("SELECT drunk_on, sum(ml) ml FROM water_log WHERE profile_id = ? AND drunk_on BETWEEN ? AND ? "
                        + "GROUP BY drunk_on")
                .params(profileId, from, to)
                .query(rs -> {
                    out.put(rs.getObject("drunk_on", LocalDate.class), rs.getInt("ml"));
                });
        return out;
    }

    public List<Weight> weights(UUID profileId, LocalDate from, LocalDate to) {
        return jdbc.sql("""
                        SELECT measured_on, weight_kg FROM body_measurements
                        WHERE profile_id = ? AND weight_kg IS NOT NULL AND measured_on BETWEEN ? AND ?
                        ORDER BY measured_on""")
                .params(profileId, from, to)
                .query((rs, i) -> new Weight(rs.getObject("measured_on", LocalDate.class), rs.getDouble("weight_kg")))
                .list();
    }

    private static LocalTime time(Time t) {
        return t == null ? null : t.toLocalTime();
    }

    /**
     * Foods to suggest in advice: what this profile ate in the last 60 days (then the rest of the family), with the
     * usual portion and the values per 100 g.
     */
    public List<eu.psapps.nyam.tips.TipEngine.Candidate> tipFoods(java.util.UUID profileId, LocalDate since) {
        return jdbc.sql("""
                        SELECT f.id, f.name, percentile_cont(0.5) WITHIN GROUP (ORDER BY i.grams) AS grams,
                               f.kcal, f.protein, coalesce(f.fiber, 0) AS fiber,
                               bool_or(e.profile_id = :p) AS own, count(*) AS n
                        FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id JOIN foods f ON f.id = i.food_id
                        WHERE e.eaten_on >= :since
                        GROUP BY f.id, f.name, f.kcal, f.protein, f.fiber
                        ORDER BY own DESC, n DESC
                        LIMIT 40""")
                .param("p", profileId).param("since", since)
                .query((rs, i) -> new eu.psapps.nyam.tips.TipEngine.Candidate(rs.getObject("id", java.util.UUID.class),
                        rs.getString("name"), Math.round(rs.getDouble("grams") / 5) * 5.0, rs.getDouble("kcal"),
                        rs.getDouble("protein"), rs.getDouble("fiber")))
                .list();
    }
}
