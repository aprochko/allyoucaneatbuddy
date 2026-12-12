package eu.psapps.nyam.ai;

import com.anthropic.models.beta.messages.BetaUsage;
import eu.psapps.nyam.config.NyamProperties;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Counts every AI request (tokens by person, day, feature and model) and the requests Claude judged off topic, for
 * the admin. No limit: the family decides by looking at the numbers. Who asks is set around the call with
 * {@link #as}; the AI classes report each response with {@link #record}.
 */
@Component
public class AiUsage {

    private static final Logger log = LoggerFactory.getLogger(AiUsage.class);
    /** The server itself (hourly advice for a profile without a login). */
    public static final UUID SERVER = new UUID(0, 0);

    private record Who(UUID userId, String feature) {}

    private static final ThreadLocal<Who> WHO = new ThreadLocal<>();

    private final JdbcClient jdbc;
    private final NyamProperties props;

    public AiUsage(JdbcClient jdbc, NyamProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    /** Runs {@code call} with its AI requests counted for {@code userId} under {@code feature}. */
    public <T> T as(UUID userId, String feature, Supplier<T> call) {
        Who before = WHO.get();
        WHO.set(new Who(userId == null ? SERVER : userId, feature));
        try {
            return call.get();
        } finally {
            if (before == null) {
                WHO.remove();
            } else {
                WHO.set(before);
            }
        }
    }

    /** One response; never fails the request it counts. */
    public void record(String model, BetaUsage usage) {
        Who w = WHO.get();
        if (w == null) {
            w = new Who(SERVER, "other");
        }
        try {
            add(w.userId(), w.feature(), model, 1, usage.inputTokens(), usage.outputTokens(),
                    usage.cacheReadInputTokens().orElse(0L), usage.cacheCreationInputTokens().orElse(0L), 0);
        } catch (RuntimeException e) {
            log.warn("AI usage not recorded: {}", e.toString());
        }
    }

    /** Claude declined a request as not about food; logged without its text. */
    public void offTopic(UUID userId, String feature) {
        log.info("AI request off topic ({}), user {}", feature, userId);
        try {
            add(userId, feature, "", 0, 0, 0, 0, 0, 1);
        } catch (RuntimeException e) {
            log.warn("AI usage not recorded: {}", e.toString());
        }
    }

    private void add(UUID userId, String feature, String model, int requests, long in, long out, long cacheRead,
            long cacheWrite, int offTopic) {
        jdbc.sql("""
                        INSERT INTO ai_usage (day, user_id, feature, model, requests, input_tokens, output_tokens,
                                              cache_read, cache_write, off_topic)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (day, user_id, feature, model) DO UPDATE SET
                            requests = ai_usage.requests + excluded.requests,
                            input_tokens = ai_usage.input_tokens + excluded.input_tokens,
                            output_tokens = ai_usage.output_tokens + excluded.output_tokens,
                            cache_read = ai_usage.cache_read + excluded.cache_read,
                            cache_write = ai_usage.cache_write + excluded.cache_write,
                            off_topic = ai_usage.off_topic + excluded.off_topic""")
                .params(LocalDate.now(props.zone()), userId, feature, model, requests, in, out, cacheRead, cacheWrite,
                        offTopic)
                .update();
    }

    /** $ per million tokens (input, output) of the Claude API, by model id prefix; cache reads cost 10 % of input,
     * writes 125 %. Approximate: for the family to see the order of magnitude. */
    static final List<Map.Entry<String, double[]>> PRICES = List.of(
            Map.entry("claude-fable-5-2", new double[] {8, 40}), Map.entry("claude-fable-5", new double[] {10, 50}),
            Map.entry("claude-opus-5-5", new double[] {4, 20}), Map.entry("claude-opus", new double[] {5, 25}),
            Map.entry("claude-sonnet-4", new double[] {3, 15}), Map.entry("claude-sonnet", new double[] {2, 10}),
            Map.entry("claude-haiku-5", new double[] {0.10, 0.50}), Map.entry("claude-haiku", new double[] {1, 5}));

    static double cost(String model, long in, long out, long cacheRead, long cacheWrite) {
        double[] p = PRICES.stream().filter(e -> model.startsWith(e.getKey())).map(Map.Entry::getValue).findFirst()
                .orElse(new double[] {0, 0});
        return (in * p[0] + cacheRead * p[0] * 0.1 + cacheWrite * p[0] * 1.25 + out * p[1]) / 1_000_000;
    }

    /** One person's (or the server's) numbers over the period, by feature. */
    public record Row(UUID userId, String name, String feature, int requests, long inputTokens, long outputTokens,
            int offTopic, double costUsd) {}

    public record Day(LocalDate day, int requests, long inputTokens, long outputTokens, int offTopic,
            double costUsd) {}

    public record Report(LocalDate from, LocalDate to, int requests, long inputTokens, long outputTokens,
            int offTopic, double costUsd, List<Row> rows, List<Day> days) {}

    private record Raw(LocalDate day, UUID userId, String name, String feature, String model, int requests, long in,
            long out, long cacheRead, long cacheWrite, int offTopic) {
        double cost() {
            return AiUsage.cost(model, in, out, cacheRead, cacheWrite);
        }
    }

    public Report report(int days) {
        LocalDate to = LocalDate.now(props.zone());
        LocalDate from = to.minusDays(days - 1L);
        List<Raw> raw = jdbc.sql("""
                        SELECT a.day, a.user_id, u.display_name, a.feature, a.model, a.requests, a.input_tokens,
                               a.output_tokens, a.cache_read, a.cache_write, a.off_topic
                        FROM ai_usage a LEFT JOIN users u ON u.id = a.user_id
                        WHERE a.day BETWEEN ? AND ?""")
                .params(from, to)
                .query((rs, i) -> new Raw(rs.getObject("day", LocalDate.class), rs.getObject("user_id", UUID.class),
                        rs.getString("display_name"), rs.getString("feature"), rs.getString("model"),
                        rs.getInt("requests"), rs.getLong("input_tokens"), rs.getLong("output_tokens"),
                        rs.getLong("cache_read"), rs.getLong("cache_write"), rs.getInt("off_topic")))
                .list();
        var rows = new java.util.TreeMap<String, Row>();
        var byDay = new java.util.TreeMap<LocalDate, Day>();
        for (Raw r : raw) {
            String name = r.name() != null ? r.name() : SERVER.equals(r.userId()) ? null : "(удалён)";
            rows.merge(r.userId() + "|" + r.feature(),
                    new Row(r.userId(), name, r.feature(), r.requests(), r.in() + r.cacheRead() + r.cacheWrite(),
                            r.out(), r.offTopic(), r.cost()),
                    (a, b) -> new Row(a.userId(), a.name(), a.feature(), a.requests() + b.requests(),
                            a.inputTokens() + b.inputTokens(), a.outputTokens() + b.outputTokens(),
                            a.offTopic() + b.offTopic(), a.costUsd() + b.costUsd()));
            byDay.merge(r.day(), new Day(r.day(), r.requests(), r.in() + r.cacheRead() + r.cacheWrite(), r.out(),
                    r.offTopic(), r.cost()),
                    (a, b) -> new Day(a.day(), a.requests() + b.requests(), a.inputTokens() + b.inputTokens(),
                            a.outputTokens() + b.outputTokens(), a.offTopic() + b.offTopic(),
                            a.costUsd() + b.costUsd()));
        }
        var list = rows.values().stream()
                .sorted(java.util.Comparator.comparingDouble(Row::costUsd).reversed()).toList();
        return new Report(from, to, list.stream().mapToInt(Row::requests).sum(),
                list.stream().mapToLong(Row::inputTokens).sum(), list.stream().mapToLong(Row::outputTokens).sum(),
                list.stream().mapToInt(Row::offTopic).sum(), list.stream().mapToDouble(Row::costUsd).sum(), list,
                List.copyOf(byDay.values()));
    }
}
