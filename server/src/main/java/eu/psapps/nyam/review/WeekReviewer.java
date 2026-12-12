package eu.psapps.nyam.review;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.anthropic.models.beta.messages.StructuredOutputConfig;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.stats.StatsView;
import eu.psapps.nyam.tips.TipEngine;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The weekly review (docs/roadmap.md, «Дальше»): only our own aggregates go to the model, so it cannot invent the
 * numbers; for anyone under 18 the prompt says nothing about weight and forbids the topic.
 */
@Service
public class WeekReviewer {

    private static final Logger log = LoggerFactory.getLogger(WeekReviewer.class);

    static final String SYSTEM = """
            You are a kind, practical nutrition coach in a family food-diary app. You get one person's week as \
            numbers the app computed (averages over fully logged days, against their personal targets from DGE/EFSA \
            references) and write a short review in Russian.

            - Use only the numbers given; never compute new targets or invent values.
            - Structure: what went well (with a number) → one or two concrete steps → one simple dish or snack idea \
            built from foods they already eat.
            - Talk about food and habits, never about the person's body or character. No words like «плохо», \
            «вредно», «нельзя», «срыв», no guilt. Say «добавь», not «перестань».
            - No medical claims or diagnoses. If intake is far below the target, suggest snacks and, for a child, \
            talking to a pediatrician.
            - Keep it short: the whole review fits on a phone screen.""";

    /** Who reads it, which decides the tone and what may be said. */
    public enum Audience { SELF, TEEN, PARENT }

    private final NyamProperties.Ai config;
    private volatile AnthropicClient client;

    private final eu.psapps.nyam.ai.AiModel model;

    private final eu.psapps.nyam.ai.AiUsage usage;

    public WeekReviewer(NyamProperties props, eu.psapps.nyam.ai.AiModel model,
            eu.psapps.nyam.ai.AiUsage usage) {
        this.usage = usage;
        this.config = props.ai();
        this.model = model;
    }

    public boolean enabled() {
        return config != null && config.enabled();
    }

    /** The question: the week's aggregates as plain lines. Static and pure, so tests see exactly what is sent. */
    static String ask(StatsView w, List<TipEngine.Tip> tips, Audience audience, String name, int age) {
        var a = w.avg();
        var t = a.target();
        StringBuilder s = new StringBuilder();
        s.append(switch (audience) {
            case SELF -> "Пиши взрослому на «вы».\n";
            case TEEN -> "Пиши подростку (" + age + " лет) на «ты», дружелюбно. Не упоминай вес, фигуру, похудение "
                    + "и «лишние» калории — только энергию для учёбы, спорта и роста.\n";
            case PARENT -> "Пиши родителю про ребёнка по имени " + name + " (" + age + " лет), на «вы». Не обсуждай "
                    + "вес и фигуру ребёнка.\n";
        });
        s.append(String.format(Locale.ROOT, "Неделя %s – %s. Записано дней: %d, полных: %d.%n", w.from(), w.to(),
                w.loggedDays(), w.fullDays()));
        s.append(String.format(Locale.ROOT, "Средние за полный день (факт / цель):%n"
                        + "- энергия %.0f / %d ккал (в коридоре цели %d дн.)%n- белок %.0f / %.0f г (в норме %d дн.)%n"
                        + "- клетчатка %.0f / %.0f г (в норме %d дн.)%n- жиры %.0f / %.0f г%n- углеводы %.0f / %.0f г%n"
                        + "- сахар %.0f г при ориентире до %.0f г (это общий сахар, включая фрукты и молоко; выше "
                        + "ориентира %d дн.)%n- соль %.1f г при ориентире до %.1f г%n",
                a.kcal(), t.kcal(), w.hit().kcal(), a.protein(), t.protein(), w.hit().protein(), a.fiber(), t.fiber(),
                w.hit().fiber(), a.fat(), t.fat(), a.carbs(), t.carbs(), a.sugar(), t.sugarMax(), w.hit().sugarOver(),
                a.salt(), t.saltMax()));
        if (a.waterMl() > 0) {
            s.append(String.format(Locale.ROOT, "- вода %d / %d мл%n", a.waterMl(), t.waterMl()));
        }
        if (w.prev() != null && w.prevFullDays() >= 3) {
            s.append(String.format(Locale.ROOT, "Неделей раньше: энергия %.0f ккал, белок %.0f г, клетчатка %.0f г, "
                    + "сахар %.0f г.%n", w.prev().kcal(), w.prev().protein(), w.prev().fiber(), w.prev().sugar()));
        }
        s.append("Приёмы пищи (средние в дни, когда были):\n");
        for (var m : w.meals()) {
            if (m.days() > 0) {
                s.append(String.format(Locale.ROOT, "- %s: %d дн., %.0f ккал, белок %.0f г, клетчатка %.0f г%s%n",
                        m.name() != null ? m.name() : m.key(), m.days(), m.avgKcal(), m.avgProtein(), m.avgFiber(),
                        m.avgTime() == null ? "" : ", около " + m.avgTime()));
            }
        }
        s.append("Чаще всего ели (по калориям): ")
                .append(w.top().kcal().stream().map(StatsView.Source::name).collect(Collectors.joining(", ")))
                .append(".\n");
        if (!w.top().sugar().isEmpty()) {
            s.append("Больше всего сахара дали: ")
                    .append(w.top().sugar().stream().limit(3).map(StatsView.Source::name)
                            .collect(Collectors.joining(", ")))
                    .append(".\n");
        }
        if (audience == Audience.SELF && w.goal() != null) {
            s.append("Цель периода: ").append(switch (w.goal()) {
                case LOSE -> "снизить вес";
                case GAIN -> "набрать вес";
                default -> "поддерживать вес";
            }).append(".\n");
        }
        if (!tips.isEmpty()) {
            s.append("Правила приложения уже отметили: ")
                    .append(tips.stream().map(TipEngine.Tip::key).collect(Collectors.joining(", ")))
                    .append(".\n");
        }
        s.append("Напиши разбор этой недели.");
        return s.toString();
    }

    static final List<String> FALLBACK_MODELS =
            List.of("claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-fable-5");

    static StructuredMessageCreateParams<Review> params(String model, String ask) {
        var b = MessageCreateParams.builder()
                .model(model)
                .maxTokens(6000L)
                .system(SYSTEM)
                .outputConfig(StructuredOutputConfig.<Review>builder()
                        .format(Review.class)
                        .effort(BetaOutputConfig.Effort.MEDIUM)
                        .build())
                .addUserMessage(ask);
        // Server-side fallback on a refusal exists only for some models (as in FoodRecognizer).
        if (FALLBACK_MODELS.stream().anyMatch(model::startsWith)) {
            b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return b.build();
    }

    public Review review(String ask) {
        if (!enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
        try {
            var response = client().beta().messages().create(params(model.current(), ask));
            usage.record(response.model().asString(), response.usage());
            var stop = response.stopReason().orElse(null);
            if (BetaStopReason.REFUSAL.equals(stop) || BetaStopReason.MAX_TOKENS.equals(stop)) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_failed");
            }
            return response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(t -> t.text())
                    .findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_GATEWAY, "ai_failed"));
        } catch (RateLimitException e) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ai_busy");
        } catch (AnthropicServiceException e) {
            log.warn("Claude API error {}: {}", e.statusCode(), e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_failed");
        } catch (AnthropicIoException e) {
            log.warn("Claude API unreachable: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "ai_unreachable");
        }
    }

    private AnthropicClient client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.builder().apiKey(config.apiKey())
                            .timeout(Duration.ofSeconds(120)).build();
                }
            }
        }
        return client;
    }
}
