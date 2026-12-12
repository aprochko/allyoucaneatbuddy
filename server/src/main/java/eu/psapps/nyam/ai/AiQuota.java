package eu.psapps.nyam.ai;

import eu.psapps.nyam.common.ApiException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * A cap on AI requests per person and day, so that the key cannot be spent on anything but the diary even by a
 * leaked session: more than a family logs in a day, far less than a misuse needs. Requests the model judged off
 * topic count tenfold. Kept in memory: a restart forgives.
 */
@Component
public class AiQuota {

    private static final Logger log = LoggerFactory.getLogger(AiQuota.class);
    static final int OFF_TOPIC_WEIGHT = 10;

    private final int daily;
    private final Map<UUID, AtomicInteger> used = new ConcurrentHashMap<>();
    private volatile LocalDate day = LocalDate.now(ZoneOffset.UTC);

    public AiQuota(@Value("${nyam.ai.daily-limit:150}") int daily) {
        this.daily = daily;
    }

    /** Counts one request of {@code userId}, or refuses it (429 ai_limit) when the day's requests are spent. */
    public void take(UUID userId) {
        if (count(userId).incrementAndGet() > daily) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ai_limit");
        }
    }

    /** The model declined a request as not about food: it weighs more, and it is logged (without the text). */
    public void offTopic(UUID userId, String feature) {
        int n = count(userId).addAndGet(OFF_TOPIC_WEIGHT - 1);
        log.warn("AI request off topic ({}), user {}, used {}/{}", feature, userId, n, daily);
    }

    private AtomicInteger count(UUID userId) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (!today.equals(day)) {
            day = today;
            used.clear();
        }
        return used.computeIfAbsent(userId, k -> new AtomicInteger());
    }
}
