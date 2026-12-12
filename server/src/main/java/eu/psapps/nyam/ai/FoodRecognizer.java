package eu.psapps.nyam.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.anthropic.models.beta.messages.StructuredOutputConfig;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Asks Claude what was eaten: from a photo, a description ("200 г гречки и котлета"), or both. One request, structured
 * output; refusals fall back to another model on the server side (the fallbacks parameter).
 */
@Service
public class FoodRecognizer {

    private static final Logger log = LoggerFactory.getLogger(FoodRecognizer.class);

    static final String SYSTEM = """
            You help a family keep a food diary. From a photo of a meal and/or a short description in Russian, list \
            what was eaten, for the diary.

            - One item per distinct food. A dish eaten as one (soup, plov, a dressed salad, pizza, a sandwich) is one \
            item; separate things on a plate (garnish, meat, vegetables, bread, a drink) are separate items.
            - Names in Russian, short and generic like a food composition table, with the cooking method: \
            «Гречка варёная», «Куриная грудка запечённая», «Огурец», «Чай с сахаром».
            - Grams: what was actually eaten. Use amounts the description gives (grams, pieces, spoons, glasses: one \
            egg 55 g, a slice of bread 30 g, a tablespoon of oil 15 g, a glass 200 ml). Otherwise estimate from the \
            plate (about 26 cm), cutlery, hands and typical portions. A drink in ml counts as grams.
            - Values per 100 g of the food as eaten, from standard composition data; carbs are available \
            carbohydrates without fiber; salt in grams of salt, not sodium.
            - Account for visible oil, butter, sauces and dressings; if something likely is hidden (frying oil, sugar \
            in tea), include your best estimate and mention it in the comment.
            - If there is no food in the photo or the text, return no items and say so in the comment.
            - The person may correct an earlier answer («котлета была больше», «добавь хлеб», «без масла»): then             return the whole updated list, keeping the items and grams the correction does not touch (the grams             in the current list may have been set by the person and are right).
            - The comment: one or two short sentences in Russian, for the person; no need to repeat the list.""";

    /** A photo for the request. */
    public record Image(byte[] data, String mediaType) {}

    private final NyamProperties.Ai config;
    private volatile AnthropicClient client;

    private final eu.psapps.nyam.ai.AiModel model;

    public FoodRecognizer(NyamProperties props, eu.psapps.nyam.ai.AiModel model) {
        this.config = props.ai();
        this.model = model;
    }

    public boolean enabled() {
        return config != null && config.enabled();
    }

    /** @param images photos of the meal (may be none); @param ask the question built by the caller */
    public Recognition recognize(List<Image> images, String ask) {
        if (!enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
        var params = params(model.current(), images, ask);
        try {
            var response = client().beta().messages().create(params);
            var stop = response.stopReason().orElse(null);
            if (BetaStopReason.REFUSAL.equals(stop)) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ai_refused");
            }
            if (BetaStopReason.MAX_TOKENS.equals(stop)) {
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

    /** The request: photo first, then the question. Medium effort for both (owner's choice, Dec 2026). */
    static final List<String> FALLBACK_MODELS =
            List.of("claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5", "claude-fable-5");

    static StructuredMessageCreateParams<Recognition> params(String model, List<Image> images, String ask) {
        List<BetaContentBlockParam> content = new ArrayList<>();
        for (Image image : images) {
            content.add(BetaContentBlockParam.ofImage(BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.of(image.mediaType()))
                    .data(Base64.getEncoder().encodeToString(image.data()))
                    .build()));
        }
        content.add(BetaContentBlockParam.ofText(ask));
        var b = MessageCreateParams.builder()
                .model(model)
                .maxTokens(8000L)
                .system(SYSTEM)
                .outputConfig(StructuredOutputConfig.<Recognition>builder()
                        .format(Recognition.class)
                        .effort(BetaOutputConfig.Effort.MEDIUM)
                        .build())
                .addUserMessageOfContentBlockParams(content);
        // Server-side fallback on a refusal exists only for some models (not Haiku): sent only to those.
        if (FALLBACK_MODELS.stream().anyMatch(model::startsWith)) {
            b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return b.build();
    }

    private AnthropicClient client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.builder()
                            .apiKey(config.apiKey())
                            .timeout(Duration.ofSeconds(90))
                            .build();
                }
            }
        }
        return client;
    }
}
