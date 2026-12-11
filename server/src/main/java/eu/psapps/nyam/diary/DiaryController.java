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
            @DecimalMin("0") @DecimalMax("100") Double salt) {}

    public record EntryInput(
            LocalDate day,
            Instant eatenAt,
            @NotNull MealType meal,
            EntrySource source,
            @Size(max = 500) String note,
            @NotEmpty @Size(max = 50) List<@Valid ItemInput> items) {}

    public record GramsInput(@DecimalMin("0.1") @DecimalMax("5000") double grams) {}

    public record DayView(LocalDate day, List<DiaryRepository.Entry> entries, Amounts totals, DailyTargets targets) {}

    private final DiaryRepository diary;
    private final FoodRepository foods;
    private final ProfileAccess access;
    private final NyamProperties props;
    private final TargetService targets;

    public DiaryController(DiaryRepository diary, FoodRepository foods, ProfileAccess access, NyamProperties props,
            TargetService targets) {
        this.targets = targets;
        this.diary = diary;
        this.foods = foods;
        this.access = access;
        this.props = props;
    }

    @GetMapping("/api/profiles/{profileId}/days/{day}")
    public DayView day(@PathVariable UUID profileId, @PathVariable LocalDate day) {
        Profile p = access.read(profileId);
        var entries = diary.day(profileId, day);
        Amounts totals = entries.stream().flatMap(e -> e.items().stream()).map(DiaryRepository.Item::amounts)
                .reduce(Amounts.ZERO, Amounts::plus);
        return new DayView(day, entries, totals, targets.on(p, day));
    }

    private Food food(ItemInput item, AuthUser user) {
        if (item.foodId() != null) {
            return foods.findById(item.foodId()).orElseThrow(() -> ApiException.bad("unknown_food"));
        }
        Estimate e = item.estimate();
        if (e == null) {
            throw ApiException.bad("food_required");
        }
        String name = e.name().strip();
        return foods.findAiByName(name).orElseGet(() -> {
            Food f = new Food(null, "AI", name, null, null, e.kcal(), e.protein(), e.fat(), e.carbs(), e.sugar(),
                    e.fiber(), e.salt(), java.util.Map.of());
            return foods.findById(foods.insert(f, user.id())).orElseThrow();
        });
    }

    @PostMapping("/api/profiles/{profileId}/meals")
    @Transactional
    public DayView add(@AuthenticationPrincipal AuthUser user, @PathVariable UUID profileId,
            @Valid @RequestBody EntryInput in) {
        access.write(user, profileId);
        Instant at = in.eatenAt() == null ? Instant.now() : in.eatenAt();
        LocalDate day = in.day() == null ? LocalDate.ofInstant(at, props.zone()) : in.day();
        UUID entry = diary.insertEntry(profileId, day, at, in.meal(),
                in.source() == null ? EntrySource.MANUAL : in.source(), blankToNull(in.note()), user.id());
        int position = 0;
        for (ItemInput item : in.items()) {
            Food food = food(item, user);
            diary.insertItem(entry, position++, food.id(), food.name(), item.grams(), Amounts.of(food, item.grams()));
        }
        return day(profileId, day);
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
