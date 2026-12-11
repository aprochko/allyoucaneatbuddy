package eu.psapps.nyam.ai;

import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.food.Food;
import eu.psapps.nyam.food.FoodRepository;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Recognition for the confirm screen: nothing is saved here; the client sends the confirmed items as a meal. */
@RestController
public class AiController {

    /** How close a database name must be to the recognized one to use the database values instead of the estimate. */
    static final double MATCH = 0.55;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");

    /** A recognized item: the estimate always, {@code food} when a database food matches the name. */
    public record ItemView(String name, double grams, double confidence, Food food, Estimate estimate) {}

    public record Estimate(double kcal, double protein, double fat, double carbs, double sugar, double fiber,
            double salt) {}

    public record RecognitionView(List<ItemView> items, String comment) {}

    private final FoodRecognizer recognizer;
    private final FoodRepository foods;

    public AiController(FoodRecognizer recognizer, FoodRepository foods) {
        this.recognizer = recognizer;
        this.foods = foods;
    }

    @GetMapping("/api/ai/status")
    public Map<String, Boolean> status() {
        return Map.of("enabled", recognizer.enabled());
    }

    @PostMapping("/api/ai/recognize")
    public RecognitionView recognize(@RequestParam(required = false) MultipartFile photo,
            @RequestParam(required = false) String text) throws IOException {
        boolean hasText = text != null && !text.isBlank();
        if ((photo == null || photo.isEmpty()) && !hasText) {
            throw ApiException.bad("nothing_to_recognize");
        }
        if (hasText && text.length() > 1000) {
            throw ApiException.bad("text_too_long");
        }
        byte[] image = null;
        String type = null;
        if (photo != null && !photo.isEmpty()) {
            type = photo.getContentType();
            if (type == null || !IMAGE_TYPES.contains(type)) {
                throw ApiException.bad("unsupported_image");
            }
            image = photo.getBytes();
        }
        Recognition r = recognizer.recognize(image, type, hasText ? text.strip() : null);
        List<ItemView> items = (r.items() == null ? List.<Recognition.Item>of() : r.items()).stream()
                .filter(i -> i.name() != null && !i.name().isBlank() && i.grams() > 0)
                .map(i -> new ItemView(i.name().strip(), Math.round(i.grams()), clamp(i.confidence()),
                        foods.bestMatch(i.name(), MATCH).orElse(null),
                        new Estimate(i.kcal100(), i.protein100(), i.fat100(), i.carbs100(), i.sugar100(),
                                i.fiber100(), i.salt100())))
                .toList();
        return new RecognitionView(items, r.comment() == null || r.comment().isBlank() ? null : r.comment().strip());
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
