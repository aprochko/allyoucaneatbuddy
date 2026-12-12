package eu.psapps.nyam.profile;

import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Sex;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ProfileRepository {

    private static final String COLUMNS = "id, user_id, name, sex, birth_date, height_cm, weight_kg, base_pal, goal, "
            + "exercise_factor, teen_view, color";

    private final JdbcClient jdbc;

    public ProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Profile map(ResultSet rs, int i) throws SQLException {
        double factor = rs.getDouble("exercise_factor");
        return new Profile(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("name"),
                Sex.valueOf(rs.getString("sex")), rs.getObject("birth_date", java.time.LocalDate.class),
                rs.getDouble("height_cm"), rs.getDouble("weight_kg"), rs.getDouble("base_pal"),
                Goal.valueOf(rs.getString("goal")), rs.wasNull() ? null : factor,
                Profile.TeenView.valueOf(rs.getString("teen_view")), rs.getString("color"));
    }

    /** Every family's profiles: for jobs of the server. */
    public List<Profile> findAll() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM profiles ORDER BY created_at").query(ProfileRepository::map).list();
    }

    public List<Profile> findAll(UUID familyId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM profiles WHERE family_id = ? ORDER BY created_at").param(familyId)
                .query(ProfileRepository::map).list();
    }

    /** The profile only if it is in the family. */
    public Optional<Profile> findById(UUID id, UUID familyId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM profiles WHERE id = ? AND family_id = ?").params(id, familyId)
                .query(ProfileRepository::map).optional();
    }

    public Optional<UUID> familyOf(UUID id) {
        return jdbc.sql("SELECT family_id FROM profiles WHERE id = ?").param(id).query(UUID.class).optional();
    }

    public Optional<Profile> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM profiles WHERE id = ?").param(id)
                .query(ProfileRepository::map).optional();
    }

    public Optional<Profile> findByUser(UUID userId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM profiles WHERE user_id = ? ORDER BY created_at LIMIT 1")
                .param(userId).query(ProfileRepository::map).optional();
    }

    public void setUser(UUID id, UUID userId) {
        jdbc.sql("UPDATE profiles SET user_id = ?, updated_at = now() WHERE id = ?").params(userId, id).update();
    }

    public UUID insert(Profile p, UUID familyId) {
        return jdbc.sql("""
                        INSERT INTO profiles (user_id, name, sex, birth_date, height_cm, weight_kg, base_pal, goal,
                                              exercise_factor, teen_view, color, family_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(p.userId(), p.name(), p.sex().name(), p.birthDate(), p.heightCm(), p.weightKg(), p.basePal(),
                        p.goal().name(), p.exerciseFactor(), p.teenView().name(), p.color(), familyId)
                .query(UUID.class).single();
    }

    public void update(Profile p) {
        jdbc.sql("""
                        UPDATE profiles SET user_id = ?, name = ?, sex = ?, birth_date = ?, height_cm = ?, weight_kg = ?,
                               base_pal = ?, goal = ?, exercise_factor = ?, teen_view = ?, color = ?, updated_at = now()
                        WHERE id = ?""")
                .params(p.userId(), p.name(), p.sex().name(), p.birthDate(), p.heightCm(), p.weightKg(), p.basePal(),
                        p.goal().name(), p.exerciseFactor(), p.teenView().name(), p.color(), p.id())
                .update();
    }

    public void delete(UUID id) {
        jdbc.sql("DELETE FROM profiles WHERE id = ?").param(id).update();
    }
}
