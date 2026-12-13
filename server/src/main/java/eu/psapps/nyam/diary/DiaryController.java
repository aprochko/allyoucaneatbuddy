package eu.psapps.nyam.diary;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.food.Food;
import eu.psapps.nyam.food.FoodRepository;
import eu.psapps.nyam.nutrition.DailyTargets;
import eu.psapps.nyam.goal.TargetService;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DiaryController {

    /**
     * One item and its grams: a food from the database ({@code foodId}), or a recognizer's estimate ({@code estimate},
     * per 100 g), which is kept as an AI food so the next time it is found by name.
     */
    public record ItemInput(UUID foodId, @Valid Estimate estimate, @DecimalMin("0.1") @DecimalMax("5000") double grams) {}

    public record Estimate(
            @NotBlank @Size(max = 200) String name,
            @DecimalMin("0") @DecimalMax("950") double kcal,
            @DecimalMin("0") @DecimalMax("100") double protein,
            @DecimalMin("0") @DecimalMax("100") double fat,
            @DecimalMin("0") @DecimalMax("100") double carbs,
            @DecimalMin("0") @DecimalMax("100") Double sugar,
            @DecimalMin("0") @DecimalMax("100") Double fiber,
            @DecimalMin("0") @DecimalMax("100") Double salt,
            /** mg per 100 g */
            @DecimalMin("0") @DecimalMax("1000") Double caffeine) {

        public Estimate(String name, double kcal, double protein, double fat, double carbs, Double sugar, Double fiber,
                Double salt) {
            this(name, kcal, protein, fat, carbs, sugar, fiber, salt, null);
        }

        java.util.Map<String, Double> nutrients() {
            return caffeine == null || caffeine <= 0 ? java.util.Map.of()
                    : java.util.Map.of(eu.psapps.nyam.nutrition.Nutrients.CAFFEINE, caffeine);
        }
    }

    public record EntryInput(
            LocalDate day,
            Instant eatenAt,
            @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String meal,
            EntrySource source,
            @Size(max = 500) String note,
            @Size(max = 4000) String prompt,
            @Size(max = 8) List<UUID> photoIds,
            @NotEmpty @Size(max = 50) List<@Valid ItemInput> items) {}

    public record GramsInput(@DecimalMin("0.1") @DecimalMax("5000") double grams) {}

    public record MealInput(@NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String meal) {}

    /** {@code meals}: the profile's meals in order, then any removed one that still has entries of this day. */
    public record DayView(LocalDate day, List<MealSlot> meals, List<DiaryRepository.Entry> entries, Amounts totals,
            DailyTargets targets) {}

    private final DiaryRepository diary;
    private final FoodRepository foods;
    private final ProfileAccess access;
    private final NyamProperties props;
    private final TargetService targets;
    private final MealSlotRepository slots;
    private final PhotoRepository photos;

    public DiaryController(DiaryRepository diary, FoodRepository foods, ProfileAccess access, NyamProperties props,
            TargetService targets, MealSlotRepository slots, PhotoRepository photos) {
        this.photos = photos;
        this.targets = targets;
        this.slots = slots;
        this.diary = diary;
        this.foods = foods;
        this.access = access;
        this.props = props;
    }

    @GetMapping("/api/profiles/{profileId}/days/{day}")
    public DayView day(@AuthenticationPrincipal AuthUser user, @PathVariable UUID profileId, @PathVariable LocalDate day) {
        Profile p = access.read(user, profileId);
        var entries = diary.day(profileId, day);
        Amounts totals = entries.stream().flatMap(e -> e.items().stream()).map(DiaryRepository.Item::amounts)
                .reduce(Amounts.ZERO, Amounts::plus);
        var meals = new java.util.ArrayList<>(slots.active(profileId));
        var all = slots.all(profileId);
        entries.stream().map(DiaryRepository.Entry::meal).distinct()
                .filter(k -> meals.stream().noneMatch(m -> m.key().equals(k)))
                .forEach(k -> meals.add(all.getOrDefault(k, new MealSlot(k, null, null))));
        return new DayView(day, meals, entries, totals, targets.on(p, day));
    }

    private String meal(UUID profileId, String key) {
        if (!slots.all(profileId).containsKey(key)) {
            throw ApiException.bad("unknown_meal");
        }
        return key;
    }

    private Food food(ItemInput item, AuthUser user) {
        if (item.foodId() != null) {
            return foods.findById(item.foodId(), user.familyId()).orElseThrow(() -> ApiException.bad("unknown_food"));
        }
        Estimate e = item.estimate();
        if (e == null) {
            throw ApiException.bad("food_required");
        }
        String name = e.name().strip();
        return foods.findAiByName(name).map(f -> withCaffeine(f, e)).orElseGet(() -> {
            Food f = new Food(null, "AI", name, null, null, e.kcal(), e.protein(), e.fat(), e.carbs(), e.sugar(),
                    e.fiber(), e.salt(), e.nutrients());
            return foods.findById(foods.insert(f, user)).orElseThrow();
        });
    }

    /** An AI food kept before caffeine was counted learns it from the new estimate. */
    private Food withCaffeine(Food f, Estimate e) {
        if (e.nutrients().isEmpty() || f.nutrients().containsKey(eu.psapps.nyam.nutrition.Nutrients.CAFFEINE)) {
            return f;
        }
        var n = new java.util.LinkedHashMap<>(f.nutrients());
        n.putAll(e.nutrients());
        Food g = new Food(f.id(), f.source(), f.name(), f.brand(), f.barcode(), f.kcal(), f.protein(), f.fat(),
                f.carbs(), f.sugar(), f.fiber(), f.salt(), n);
        foods.update(f.id(), g);
        return g;
    }

    @PostMapping("/api/profiles/{profileId}/meals")
    @Transactional
    public DayView add(@AuthenticationPrincipal AuthUser user, @PathVariable UUID profileId,
            @Valid @RequestBody EntryInput in) {
        LocalDate day = insert(user, profileId, in);
        return day(user, profileId, day);
    }

    /** Logs an entry and returns its id (the meal planner marks its portion eaten with it). */
    @Transactional
    public UUID insertEntry(AuthUser user, UUID profileId, EntryInput in) {
        return insertWithId(user, profileId, in);
    }

    private LocalDate insert(AuthUser user, UUID profileId, EntryInput in) {
        insertWithId(user, profileId, in);
        Instant at = in.eatenAt() == null ? Instant.now() : in.eatenAt();
        return in.day() == null ? LocalDate.ofInstant(at, props.zone()) : in.day();
    }

    private UUID insertWithId(AuthUser user, UUID profileId, EntryInput in) {
        access.write(user, profileId);
        Instant at = in.eatenAt() == null ? Instant.now() : in.eatenAt();
        LocalDate day = in.day() == null ? LocalDate.ofInstant(at, props.zone()) : in.day();
        UUID entry = diary.insertEntry(profileId, day, at, meal(profileId, in.meal()),
                in.source() == null ? EntrySource.MANUAL : in.source(), blankToNull(in.note()), blankToNull(in.prompt()),
                user.id());
        if (in.photoIds() != null) {
            photos.link(entry, user.id(), in.photoIds());
        }
        int position = 0;
        for (ItemInput item : in.items()) {
            Food food = food(item, user);
            diary.insertItem(entry, position++, food.id(), food.name(), item.grams(), Amounts.of(food, item.grams()));
        }
        return entry;
    }

    @PutMapping("/api/meals/{entryId}/items/{itemId}")
    public void changeGrams(@AuthenticationPrincipal AuthUser user, @PathVariable UUID entryId,
            @PathVariable UUID itemId, @Valid @RequestBody GramsInput in) {
        UUID profileId = diary.profileOfEntry(entryId).orElseThrow(ApiException::notFound);
        access.write(user, profileId);
        var item = diary.findItem(entryId, itemId).orElseThrow(ApiException::notFound);
        // Scale the snapshot: the food may have changed or be gone since.
        double k = in.grams() / item.grams();
        var a = item.amounts();
        var micro = new java.util.LinkedHashMap<String, Double>();
        a.nutrients().forEach((key, v) -> micro.put(key, Amounts.round(v * k, 3)));
        diary.updateItem(itemId, in.grams(), new Amounts(Amounts.round(a.kcal() * k, 1),
                Amounts.round(a.protein() * k, 1), Amounts.round(a.fat() * k, 1), Amounts.round(a.carbs() * k, 1),
                Amounts.round(a.sugar() * k, 1), Amounts.round(a.fiber() * k, 1), Amounts.round(a.salt() * k, 2),
                micro));
    }

    @DeleteMapping("/api/meals/{entryId}/items/{itemId}")
    public void deleteItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID entryId,
            @PathVariable UUID itemId) {
        UUID profileId = diary.profileOfEntry(entryId).orElseThrow(ApiException::notFound);
        access.write(user, profileId);
        diary.deleteItem(entryId, itemId);
    }

    /** A meal photo: of an entry, for whoever may see that profile; not yet saved, only for who uploaded it. */
    @GetMapping("/api/photos/{id}")
    public org.springframework.http.ResponseEntity<byte[]> photo(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID id) {
        var p = photos.find(id).orElseThrow(ApiException::notFound);
        if (p.entryId() != null) {
            access.read(user, diary.profileOfEntry(p.entryId()).orElseThrow(ApiException::notFound));
        } else if (!user.id().equals(p.createdBy())) {
            throw ApiException.notFound();
        }
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(p.mediaType()))
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(30)).cachePrivate())
                .body(p.data());
    }

    /** Moves an entry to another meal of its day. */
    @PutMapping("/api/meals/{entryId}/meal")
    public void move(@AuthenticationPrincipal AuthUser user, @PathVariable UUID entryId,
            @Valid @RequestBody MealInput in) {
        UUID profileId = diary.profileOfEntry(entryId).orElseThrow(ApiException::notFound);
        access.write(user, profileId);
        diary.setMeal(entryId, meal(profileId, in.meal()));
    }

    @DeleteMapping("/api/meals/{entryId}")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID entryId) {
        UUID profileId = diary.profileOfEntry(entryId).orElseThrow(ApiException::notFound);
        access.write(user, profileId);
        diary.deleteEntry(entryId);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
