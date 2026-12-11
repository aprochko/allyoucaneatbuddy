package eu.psapps.nyam.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** After 5 wrong passwords for a login, the next tries wait 15 minutes. */
@Component
public class LoginThrottle {

    private static final int MAX_FAILS = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);

    private record Fails(int count, Instant last) {}

    private final ConcurrentHashMap<String, Fails> fails = new ConcurrentHashMap<>();

    public boolean allowed(String key) {
        Fails f = fails.get(key);
        return f == null || f.count() < MAX_FAILS || f.last().plus(LOCK).isBefore(Instant.now());
    }

    public void failed(String key) {
        fails.merge(key, new Fails(1, Instant.now()), (a, b) -> new Fails(
                a.last().plus(LOCK).isBefore(b.last()) ? 1 : a.count() + 1, b.last()));
    }

    public void succeeded(String key) {
        fails.remove(key);
    }
}
