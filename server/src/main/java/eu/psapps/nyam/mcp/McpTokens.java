package eu.psapps.nyam.mcp;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.auth.Role;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * A person's tokens for assistants: whoever holds one acts as that person (same rights as in the app). Only the
 * SHA-256 is kept; the token itself is shown once, when it is made. They do not expire: the person revokes them.
 */
@Service
public class McpTokens {

    public static final String PREFIX = "nyam_";
    private static final Duration TOUCH_EVERY = Duration.ofMinutes(10);

    public record Token(UUID id, String label, Instant createdAt, Instant lastUsedAt) {}

    /** For admins: a token with whose it is. */
    public record OwnedToken(UUID id, String label, Instant createdAt, Instant lastUsedAt, UUID userId,
            String userName) {}

    private final JdbcClient jdbc;
    private final SecureRandom random = new SecureRandom();

    public McpTokens(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A new token; the plain value is returned only here. */
    public String issue(UUID userId, String label) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("INSERT INTO mcp_tokens (user_id, token_hash, label) VALUES (?, ?, ?)")
                .params(userId, hash(token), label).update();
        return token;
    }

    public List<Token> list(UUID userId) {
        return jdbc.sql("SELECT id, label, created_at, last_used_at FROM mcp_tokens WHERE user_id = ? "
                        + "ORDER BY created_at DESC")
                .param(userId)
                .query((rs, i) -> new Token(rs.getObject("id", UUID.class), rs.getString("label"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("last_used_at") == null ? null : rs.getTimestamp("last_used_at").toInstant()))
                .list();
    }

    /** Everyone's tokens, for admins. */
    public List<OwnedToken> listAll(UUID familyId) {
        return jdbc.sql("SELECT t.id, t.label, t.created_at, t.last_used_at, t.user_id, u.display_name "
                        + "FROM mcp_tokens t JOIN users u ON u.id = t.user_id WHERE u.family_id = ? ORDER BY u.display_name, t.created_at DESC")
                .param(familyId)
                .query((rs, i) -> new OwnedToken(rs.getObject("id", UUID.class), rs.getString("label"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("last_used_at") == null ? null : rs.getTimestamp("last_used_at").toInstant(),
                        rs.getObject("user_id", UUID.class), rs.getString("display_name")))
                .list();
    }

    /** Admins revoke anyone's token. */
    public boolean revokeAny(UUID familyId, UUID id) {
        return jdbc.sql("DELETE FROM mcp_tokens t USING users u WHERE t.id = ? AND u.id = t.user_id AND u.family_id = ?")
                .params(id, familyId).update() > 0;
    }

    public boolean revoke(UUID userId, UUID id) {
        return jdbc.sql("DELETE FROM mcp_tokens WHERE id = ? AND user_id = ?").params(id, userId).update() > 0;
    }

    private record Row(UUID tokenId, Instant lastUsed, UUID userId, String login, String name, Role role, UUID familyId,
            boolean owner) {}

    public Optional<AuthUser> authenticate(String token) {
        if (token == null || !token.startsWith(PREFIX) || token.length() > 128) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        return jdbc.sql("""
                        SELECT t.id, t.last_used_at, u.id AS uid, u.login, u.display_name, u.role, u.family_id, u.owner
                        FROM mcp_tokens t JOIN users u ON u.id = t.user_id WHERE t.token_hash = ?""")
                .param(hash(token))
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class),
                        rs.getTimestamp("last_used_at") == null ? null : rs.getTimestamp("last_used_at").toInstant(),
                        rs.getObject("uid", UUID.class), rs.getString("login"), rs.getString("display_name"),
                        Role.valueOf(rs.getString("role")), rs.getObject("family_id", UUID.class), rs.getBoolean("owner")))
                .optional()
                .map(r -> {
                    if (r.lastUsed() == null || r.lastUsed().plus(TOUCH_EVERY).isBefore(now)) {
                        jdbc.sql("UPDATE mcp_tokens SET last_used_at = ? WHERE id = ?")
                                .params(Timestamp.from(now), r.tokenId()).update();
                    }
                    return new AuthUser(r.userId(), r.login(), r.name(), r.role(), null, r.familyId(),
                            r.owner());
                });
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether the person's assistant sees the whole family (true) or only their own profile (false, the default). */
    public boolean family(UUID userId) {
        return jdbc.sql("SELECT mcp_family FROM users WHERE id = ?").param(userId).query(Boolean.class).optional()
                .orElse(false);
    }

    public void setFamily(UUID userId, boolean family) {
        jdbc.sql("UPDATE users SET mcp_family = ? WHERE id = ?").params(family, userId).update();
    }
}
