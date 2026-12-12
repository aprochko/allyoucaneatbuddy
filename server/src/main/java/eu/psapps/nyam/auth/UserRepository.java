package eu.psapps.nyam.auth;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    public record User(UUID id, String login, String passwordHash, String displayName, Role role, UUID familyId,
            boolean owner) {}

    private static final String COLUMNS = "id, login, password_hash, display_name, role, family_id, owner";

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static User map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new User(rs.getObject("id", UUID.class), rs.getString("login"), rs.getString("password_hash"),
                rs.getString("display_name"), Role.valueOf(rs.getString("role")),
                rs.getObject("family_id", UUID.class), rs.getBoolean("owner"));
    }

    public Optional<User> findByLogin(String login) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE lower(login) = lower(?)")
                .param(login).query(UserRepository::map).optional();
    }

    public Optional<User> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE id = ?").param(id).query(UserRepository::map).optional();
    }

    public List<User> findAll(UUID familyId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM users WHERE family_id = ? ORDER BY created_at").param(familyId)
                .query(UserRepository::map).list();
    }

    public boolean any() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users)").query(Boolean.class).single();
    }

    public UUID create(String login, String passwordHash, String displayName, Role role, UUID familyId) {
        return jdbc.sql("INSERT INTO users (login, password_hash, display_name, role, family_id) VALUES (?, ?, ?, ?, ?) "
                        + "RETURNING id")
                .params(login, passwordHash, displayName, role.name(), familyId).query(UUID.class).single();
    }

    public void setOwner(UUID id, boolean owner) {
        jdbc.sql("UPDATE users SET owner = ? WHERE id = ?").params(owner, id).update();
    }

    public void setPassword(UUID id, String passwordHash) {
        jdbc.sql("UPDATE users SET password_hash = ? WHERE id = ?").params(passwordHash, id).update();
    }

    public void setRole(UUID id, Role role) {
        jdbc.sql("UPDATE users SET role = ? WHERE id = ?").params(role.name(), id).update();
    }

    public void setDisplayName(UUID id, String name) {
        jdbc.sql("UPDATE users SET display_name = ? WHERE id = ?").params(name, id).update();
    }

    public void delete(UUID id) {
        jdbc.sql("DELETE FROM users WHERE id = ?").param(id).update();
    }

    /** The app's header shows the whole family (default) or only the person's own diary. */
    public boolean showFamily(UUID id) {
        return jdbc.sql("SELECT show_family FROM users WHERE id = ?").param(id).query(Boolean.class).optional().orElse(true);
    }

    public void setShowFamily(UUID id, boolean show) {
        jdbc.sql("UPDATE users SET show_family = ? WHERE id = ?").params(show, id).update();
    }
}
