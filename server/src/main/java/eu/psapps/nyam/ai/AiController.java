package eu.psapps.nyam.ai;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.diary.PhotoRepository;
import eu.psapps.nyam.food.Food;
import eu.psapps.nyam.food.FoodRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The meal chat: each message goes with the conversation so far (the person's earlier messages, the photos, the list
 * as it stands now) and Claude answers with the whole list. Nothing goes into the diary here: the client saves the
 * confirmed list as a meal (with the messages as its prompt and the photos linked to it).
 */
@RestController
public class AiController {

    /** How close a database name must be to the recognized one to use the database values instead of the estimate. */
    static final double MATCH = 0.55;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final int MAX_PHOTOS = 6;
    private static final int MAX_TEXT = 1000;

    /** A recognized item: the estimate always, {@code food} when a database food matches the name. */
    public record ItemView(String name, double grams, double confidence, Food food, Estimate estimate) {}

    /** {@code caffeine}: mg per 100 g, null when the food has none. */
    public record Estimate(double kcal, double protein, double fat, double carbs, double sugar, double fiber,
            double salt, Double caffeine) {}

    /** {@code photoIds}: every photo of this conversation, to send back with the next message and with the meal. */
    public record RecognitionView(List<ItemView> items, String comment, List<UUID> photoIds) {}

    /** An item of the list as the person sees it now (grams possibly changed by hand). */
    record Current(String name, double grams) {}

    private static final TypeReference<List<Current>> CURRENT = new TypeReference<>() {};

    private final FoodRecognizer recognizer;
    private final FoodRepository foods;
    private final PhotoRepository photos;
    private final JsonMapper json;

    private final AiUsage usage;

    public AiController(FoodRecognizer recognizer, FoodRepository foods, PhotoRepository photos, JsonMapper json,
            AiUsage usage) {
        this.usage = usage;
        this.recognizer = recognizer;
        this.foods = foods;
        this.photos = photos;
        this.json = json;
    }

    @GetMapping("/api/ai/status")
    public Map<String, Boolean> status() {
        return Map.of("enabled", recognizer.enabled());
    }

    /**
     * @param photo new photos with this message (several when the person attached or queued more than one); @param photoIds the earlier photos of the conversation;
     * @param text this message; @param history the person's earlier messages; @param items the list now (JSON)
     */
    @PostMapping("/api/ai/recognize")
    public RecognitionView recognize(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) List<MultipartFile> photo,
            @RequestParam(required = false) List<UUID> photoIds,
            @RequestParam(required = false) String text,
            @RequestParam(required = false) List<String> history,
            @RequestParam(required = false) String items) throws IOException {
        if (!recognizer.enabled()) {
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
        String message = text == null || text.isBlank() ? null : text.strip();
        List<String> earlier = history == null ? List.of()
                : history.stream().filter(h -> h != null && !h.isBlank()).map(String::strip).toList();
        if (message != null && message.length() > MAX_TEXT
                || earlier.size() > 20 || earlier.stream().anyMatch(h -> h.length() > MAX_TEXT)) {
            throw ApiException.bad("text_too_long");
        }
        List<FoodRecognizer.Image> images = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (UUID id : photoIds == null ? List.<UUID>of() : photoIds) {
            var p = photos.find(id).filter(x -> user.id().equals(x.createdBy())).orElseThrow(ApiException::notFound);
            images.add(new FoodRecognizer.Image(p.data(), p.mediaType()));
            ids.add(id);
        }
        List<MultipartFile> fresh = photo == null ? List.of() : photo.stream().filter(f -> !f.isEmpty()).toList();
        for (MultipartFile f : fresh) {
            String type = f.getContentType();
            if (type == null || !IMAGE_TYPES.contains(type)) {
                throw ApiException.bad("unsupported_image");
            }
        }
        if (images.size() + fresh.size() > MAX_PHOTOS) {
            throw ApiException.bad("too_many_photos");
        }
        if (message == null && fresh.isEmpty()) {
            throw ApiException.bad("nothing_to_recognize");
        }
        for (MultipartFile f : fresh) {
            byte[] data = f.getBytes();
            images.add(new FoodRecognizer.Image(data, f.getContentType()));
            ids.add(photos.insert(user.id(), f.getContentType(), data));
        }
        List<Current> current = items == null || items.isBlank() ? List.of() : json.readValue(items, CURRENT);
        if (current.size() > 50) {
            throw ApiException.bad("too_many_items");
        }

        String question = ask(!images.isEmpty(), earlier, message, fresh.size(), current);
        Recognition r = usage.as(user.id(), "recognize", () -> recognizer.recognize(images, question));
        if (r.offTopic()) {
            usage.offTopic(user.id(), "recognize");
            return new RecognitionView(List.of(), blankToDefault(r.comment()), ids);
        }
        List<ItemView> found = (r.items() == null ? List.<Recognition.Item>of() : r.items()).stream()
                .filter(i -> i.name() != null && !i.name().isBlank() && i.grams() > 0)
                .map(i -> new ItemView(i.name().strip(), Math.round(i.grams()), clamp(i.confidence()),
                        foods.bestMatch(i.name(), MATCH, user.familyId()).orElse(null),
                        new Estimate(i.kcal100(), i.protein100(), i.fat100(), i.carbs100(), i.sugar100(),
                                i.fiber100(), i.salt100(), caffeine(i.caffeineMg100()))))
                .toList();
        return new RecognitionView(found, r.comment() == null || r.comment().isBlank() ? null : r.comment().strip(),
                ids);
    }

    /** A package's nutrition table as read from a photo: values per 100 g, null where it was not readable. */
    public record LabelView(boolean found, String name, String brand, Double kcal, Double protein, Double fat,
            Double carbs, Double sugar, Double fiber, Double salt, String comment) {}

    /** Reads a label for the new-food form; nothing is stored (the person checks the values and saves the food). */
    @PostMapping("/api/ai/label")
    public LabelView label(@AuthenticationPrincipal AuthUser user, @RequestParam MultipartFile photo)
            throws IOException {
        if (!recognizer.enabled()) {
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
        String type = photo.getContentType();
        if (photo.isEmpty() || type == null || !IMAGE_TYPES.contains(type)) {
            throw ApiException.bad("unsupported_image");
        }
        var image = new FoodRecognizer.Image(photo.getBytes(), type);
        Label l = usage.as(user.id(), "label", () -> recognizer.readLabel(image));
        return view(l);
    }

    static LabelView view(Label l) {
        Double kcal = value(l.kcal100(), 950);
        boolean found = l.found() && kcal != null;
        return new LabelView(found, blank(l.name()), blank(l.brand()), kcal, value(l.protein100(), 100),
                value(l.fat100(), 100), value(l.carbs100(), 100), value(l.sugar100(), 100), value(l.fiber100(), 100),
                value(l.salt100(), 100), blank(l.comment()));
    }

    static Double caffeine(double mg100) {
        return mg100 > 0 && mg100 <= 1000 && !Double.isNaN(mg100) ? Math.round(mg100 * 10) / 10.0 : null;
    }

    private static Double value(double v, double max) {
        return v < 0 || v > max || Double.isNaN(v) ? null : Math.round(v * 10) / 10.0;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /** The question for Claude: the first message as is; later ones as a correction of the current list. */
    static String ask(boolean photos, List<String> earlier, String message, int newPhotos, List<Current> current) {
        boolean newPhoto = newPhotos > 0;
        if (current.isEmpty() && earlier.isEmpty()) {
            if (!photos) {
                return "Что съедено: " + message;
            }
            String what = newPhotos > 1 ? "Что на фото (" + newPhotos + " фото одной еды или нескольких блюд)?"
                    : "Что на фото?";
            return message == null ? what : what + " Пояснение: " + message;
        }
        var b = new StringBuilder("Сообщения человека по порядку:\n");
        int n = 1;
        for (String h : earlier) {
            b.append(n++).append(". ").append(h).append('\n');
        }
        String photosNote = newPhotos > 1 ? "новые фото: " + newPhotos : "новое фото";
        b.append(n).append(". ").append(message != null ? message : "(" + photosNote + ")")
                .append(newPhoto && message != null ? " (и " + photosNote + ")" : "").append('\n');
        b.append("\nСписок сейчас (граммы человек мог поправить сам):\n");
        if (current.isEmpty()) {
            b.append("(пусто)\n");
        }
        for (Current c : current) {
            b.append("- ").append(c.name()).append(", ").append(Math.round(c.grams())).append(" г\n");
        }
        b.append("\nПоследнее сообщение уточняет или дополняет этот список. Верни полный обновлённый список.");
        return b.toString();
    }

    private static String blankToDefault(String s) {
        return s == null || s.isBlank() ? "Я помогаю только с питанием и дневником еды." : s.strip();
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
