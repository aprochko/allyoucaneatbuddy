package eu.psapps.nyam.assistant;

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
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** One turn of the diary assistant: the system prompt carries the rules and the person's day, the messages the talk. */
@Service
public class Assistant {

    private static final Logger log = LoggerFactory.getLogger(Assistant.class);

    static final String RULES = """
            You are the assistant inside a family food-diary app. You see one person's diary for one day and their \
            last week as numbers the app computed, against personal targets from DGE/EFSA references. Answer in \
            Russian.

            You can:
            - answer questions about this day and week (what is left for today, where protein or fiber came from, \
            what to eat for dinner to fit the targets), using only the numbers given;
            - fix the diary: when the person says a weight was wrong, an item is not theirs, or a record is in the \
            wrong meal, propose changes (SET_GRAMS, DELETE_ITEM, MOVE_ENTRY) referring to items by their #number. \
            The person confirms each change with a tap, so say what you propose, not that it is done;
            - change goals: when the person asks to update their goals or says something that changes them \
            (breastfeeding, wanting to watch caffeine, a new target weight), propose one goal setting in goals. \
            The app then recomputes the targets (for BREASTFEEDING by DGE: +500 kcal, +23 g protein, more drinks, \
            iodine and folate, caffeine up to 200 mg). Say what you propose, not that it is done. If the data says \
            goals are read-only for this person, do not propose;
            - give practical food advice.

            You cannot add new food: for that the person uses the «+» button. Say so when asked. Nutrients the app \
            can show are the ones in the data (energy, protein, fat, carbs, fiber, sugar, salt, water, caffeine); \
            caffeine shows on the day with the CAFFEINE or BREASTFEEDING focus.
            Never invent numbers that are not in the data; estimates of a dish you are asked about are fine when \
            marked as approximate. Talk about food and habits, never about the body or character; no guilt, no \
            medical diagnoses (for a child, suggest a pediatrician when something looks off). Keep replies short.""";

    static final List<String> FALLBACK_MODELS =
            List.of("claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-fable-5");

    public record Turn(boolean fromPerson, String text) {}

    private final NyamProperties.Ai config;
    private volatile AnthropicClient client;

    private final eu.psapps.nyam.ai.AiModel model;

    private final eu.psapps.nyam.ai.AiUsage usage;

    public Assistant(NyamProperties props, eu.psapps.nyam.ai.AiModel model,
            eu.psapps.nyam.ai.AiUsage usage) {
        this.usage = usage;
        this.config = props.ai();
        this.model = model;
    }

    static StructuredMessageCreateParams<Answer> params(String model, String context, List<Turn> turns) {
        var b = MessageCreateParams.builder()
                .model(model)
                .maxTokens(4000L)
                .system(RULES + eu.psapps.nyam.ai.Scope.RULES + "\n\n" + context)
                .outputConfig(StructuredOutputConfig.<Answer>builder()
                        .format(Answer.class)
                        .effort(BetaOutputConfig.Effort.LOW)
                        .build());
        for (Turn t : turns) {
            if (t.fromPerson()) {
                b.addUserMessage(t.text());
            } else {
                b.addAssistantMessage(t.text());
            }
        }
        if (FALLBACK_MODELS.stream().anyMatch(model::startsWith)) {
            b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return b.build();
    }

    public Answer answer(String context, List<Turn> turns) {
        if (config == null || !config.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
        try {
            var response = client().beta().messages().create(params(model.current(), context, turns));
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
                            .timeout(Duration.ofSeconds(90)).build();
                }
            }
        }
        return client;
    }
}
