package eu.psapps.nyam.auth;

import eu.psapps.nyam.config.NyamProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Opaque session tokens, as in pslink: the database keeps only their SHA-256. Expiry slides: a token used
 * within the TTL stays valid.
 */
@Service
public class TokenService {

    private static final Duration TOUCH_EVERY = Duration.ofMinutes(10);

    private final JdbcClient jdbc;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    public TokenService(JdbcClient jdbc, NyamProperties props) {
        this.jdbc = jdbc;
        this.ttl = props.auth().tokenTtl();
    }

    public String issue(UUID userId, String device) {
        String token = randomToken();
        String name = device == null || device.isBlank() ? "Неизвестное устройство" : device.strip();
        jdbc.sql("INSERT INTO auth_tokens (user_id, token_hash, device, expires_at) VALUES (?, ?, ?, ?)")
                .params(userId, hash(token), name.length() > 128 ? name.substring(0, 128) : name,
                        Timestamp.from(Instant.now().plus(ttl)))
                .update();
        return token;
    }

    private record Row(UUID tokenId, Instant lastUsed, UUID userId, String login, String name, Role role, UUID familyId,
            boolean owner) {}

    public Optional<AuthUser> authenticate(String token) {
        if (token == null || token.isBlank() || token.length() > 128) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        return jdbc.sql("""
                        SELECT t.id, t.last_used_at, u.id AS uid, u.login, u.display_name, u.role, u.family_id, u.owner
                        FROM auth_tokens t JOIN users u ON u.id = t.user_id
                        WHERE t.token_hash = ? AND t.expires_at > now()""")
                .param(hash(token))
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getTimestamp("last_used_at").toInstant(),
                        rs.getObject("uid", UUID.class), rs.getString("login"), rs.getString("display_name"),
                        Role.valueOf(rs.getString("role")), rs.getObject("family_id", UUID.class), rs.getBoolean("owner")))
                .optional()
                .map(r -> {
                    if (r.lastUsed().plus(TOUCH_EVERY).isBefore(now)) {
                        jdbc.sql("UPDATE auth_tokens SET last_used_at = ?, expires_at = ? WHERE id = ?")
                                .params(Timestamp.from(now), Timestamp.from(now.plus(ttl)), r.tokenId()).update();
                    }
                    return new AuthUser(r.userId(), r.login(), r.name(), r.role(), r.tokenId(), r.familyId(),
                            r.owner());
                });
    }

    public void revoke(UUID tokenId) {
        jdbc.sql("DELETE FROM auth_tokens WHERE id = ?").param(tokenId).update();
    }

    public void revokeAll(UUID userId) {
        jdbc.sql("DELETE FROM auth_tokens WHERE user_id = ?").param(userId).update();
    }

    public void revokeOthers(UUID userId, UUID keep) {
        jdbc.sql("DELETE FROM auth_tokens WHERE user_id = ? AND id <> ?").params(userId, keep).update();
    }

    @Scheduled(fixedDelayString = "PT1H")
    public void purgeExpired() {
        jdbc.sql("DELETE FROM auth_tokens WHERE expires_at < now()").update();
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
