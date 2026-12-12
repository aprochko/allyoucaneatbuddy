package eu.psapps.nyam.auth;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Families on this server: each has its own people, profiles and foods. */
@Repository
public class FamilyRepository {

    public record Family(UUID id, String name, Instant createdAt, int people, int profiles) {}

    private final JdbcClient jdbc;

    public FamilyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID create(String name) {
        return jdbc.sql("INSERT INTO families (name) VALUES (?) RETURNING id").param(name).query(UUID.class).single();
    }

    public List<Family> findAll() {
        return jdbc.sql("""
                        SELECT f.id, f.name, f.created_at,
                               (SELECT count(*) FROM users u WHERE u.family_id = f.id) AS people,
                               (SELECT count(*) FROM profiles p WHERE p.family_id = f.id) AS profiles
                        FROM families f ORDER BY f.created_at""")
                .query((rs, i) -> new Family(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getTimestamp("created_at").toInstant(), rs.getInt("people"), rs.getInt("profiles")))
                .list();
    }

    public Optional<String> name(UUID id) {
        return jdbc.sql("SELECT name FROM families WHERE id = ?").param(id).query(String.class).optional();
    }

    public boolean rename(UUID id, String name) {
        return jdbc.sql("UPDATE families SET name = ? WHERE id = ?").params(name, id).update() > 0;
    }

    /** Everything of the family goes with it: people, profiles, diary, its own foods. */
    public boolean delete(UUID id) {
        return jdbc.sql("DELETE FROM families WHERE id = ?").param(id).update() > 0;
    }
}
