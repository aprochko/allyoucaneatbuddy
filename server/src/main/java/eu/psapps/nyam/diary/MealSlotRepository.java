package eu.psapps.nyam.diary;

import java.sql.Time;
import java.time.LocalTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MealSlotRepository {

    /** A profile that never changed its list has these. */
    public static final List<MealSlot> DEFAULTS = List.of(
            new MealSlot("BREAKFAST", null, LocalTime.of(5, 0)),
            new MealSlot("LUNCH", null, LocalTime.of(11, 0)),
            new MealSlot("DINNER", null, LocalTime.of(16, 0)),
            new MealSlot("SNACK", null, null));

    private record Row(String key, String name, LocalTime startsAt, boolean archived) {
        MealSlot slot() {
            return new MealSlot(key, name, startsAt);
        }
    }

    private final JdbcClient jdbc;

    public MealSlotRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private List<Row> rows(UUID profileId) {
        return jdbc.sql("SELECT key, name, starts_at, archived FROM meal_slots WHERE profile_id = ? ORDER BY position")
                .param(profileId)
                .query((rs, i) -> {
                    Time t = rs.getTime("starts_at");
                    return new Row(rs.getString("key"), rs.getString("name"), t == null ? null : t.toLocalTime(),
                            rs.getBoolean("archived"));
                })
                .list();
    }

    /** The current list, in order. */
    public List<MealSlot> active(UUID profileId) {
        List<Row> rows = rows(profileId);
        return rows.isEmpty() ? DEFAULTS : rows.stream().filter(r -> !r.archived()).map(Row::slot).toList();
    }

    /** Every slot the profile ever had, by key (for entries logged into one removed since). */
    public Map<String, MealSlot> all(UUID profileId) {
        List<Row> rows = rows(profileId);
        var map = DEFAULTS.stream().collect(Collectors.toMap(MealSlot::key, Function.identity(), (a, b) -> a,
                java.util.LinkedHashMap::new));
        rows.forEach(r -> map.put(r.key(), r.slot()));
        return map;
    }

    /**
     * Replaces the list: slots in the given order, a slot without a key gets a new one; the slots left out are
     * archived (their entries keep them). Returns the new list.
     */
    public List<MealSlot> replace(UUID profileId, List<MealSlot> slots) {
        if (rows(profileId).isEmpty()) {
            // the defaults become rows first, so those left out are archived like any other
            int i = 0;
            for (MealSlot d : DEFAULTS) {
                upsert(profileId, d, i++, true);
            }
        }
        jdbc.sql("UPDATE meal_slots SET archived = true WHERE profile_id = ?").param(profileId).update();
        int position = 0;
        for (MealSlot s : slots) {
            String key = s.key() != null ? s.key() : "c" + HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextInt());
            upsert(profileId, new MealSlot(key, s.name(), s.startsAt()), position++, false);
        }
        return active(profileId);
    }

    private void upsert(UUID profileId, MealSlot s, int position, boolean archived) {
        jdbc.sql("""
                        INSERT INTO meal_slots (profile_id, key, name, starts_at, position, archived)
                        VALUES (?, ?, ?, ?, ?, ?)
                        ON CONFLICT (profile_id, key) DO UPDATE SET name = excluded.name,
                            starts_at = excluded.starts_at, position = excluded.position, archived = excluded.archived""")
                .params(profileId, s.key(), s.name(), s.startsAt() == null ? null : Time.valueOf(s.startsAt()),
                        position, archived)
                .update();
    }
}
