package eu.psapps.nyam.plan;

import eu.psapps.nyam.ai.AiUsage;
import eu.psapps.nyam.ai.FoodRecognizer;
import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.diary.DiaryController;
import eu.psapps.nyam.diary.EntrySource;
import eu.psapps.nyam.diary.MealSlot;
import eu.psapps.nyam.diary.MealSlotRepository;
import eu.psapps.nyam.fridge.Fridge;
import eu.psapps.nyam.fridge.FridgeService;
import eu.psapps.nyam.goal.TargetService;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileAccess;
import eu.psapps.nyam.profile.ProfileRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The meal planner: "cook now" from what is at home, a week's menu made in the background, the shopping list, and
 * "eaten" that puts a planned portion into the diary. Plans belong to the family; each person's portion comes from
 * their own targets (see {@link Portions}).
 */
@RestController
public class PlanController {

    private static final Logger log = LoggerFactory.getLogger(PlanController.class);
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final int MAX_PHOTOS = 6;
    static final List<String> MEALS = List.of("BREAKFAST", "LUNCH", "DINNER", "SNACK");

    public record PortionView(UUID profileId, String name, Integer grams, UUID entryId) {}

    public record DishView(String name, double kcal100, double protein100, double fat100, double carbs100,
            double sugar100, double fiber100, double salt100, List<PlanAi.Ingredient> ingredients, double yieldGrams,
            String why, List<PortionView> portions) {}

    public record NowView(List<DishView> dishes, List<PlanAi.HomeItem> home, String comment) {}

    public record ItemView(UUID id, LocalDate day, String meal, String name, double kcal100, double protein100,
            double fat100, double carbs100, double fiber100, List<Portions.Ingredient> ingredients,
            double yieldGrams, String note, List<PortionView> portions, List<String> ranOut) {}

    /** A person's planned day: energy of the planned portions against what those meals should bring. */
    public record PersonDay(UUID profileId, String name, int plannedKcal, int expectedKcal, Portions.Status status) {}

    public record DayCheck(LocalDate day, List<PersonDay> people) {}

    public record PlanView(LocalDate from, LocalDate to, List<ItemView> items, List<DayCheck> days,
            List<PlanRepository.ShoppingItem> shopping, PlanRepository.Job job) {}

    public record PortionInput(@NotNull UUID profileId, @DecimalMin("1") @DecimalMax("3000") double grams) {}

    public record ItemInput(@NotNull LocalDate day, @NotBlank String meal, @NotNull PlanAi.Dish dish,
            @NotNull @Size(min = 1, max = 12) List<@Valid PortionInput> portions) {}

    public record GramsInput(@DecimalMin("1") @DecimalMax("3000") double grams) {}

    public record EatenInput(@NotNull UUID profileId, @DecimalMin("1") @DecimalMax("3000") Double grams) {}

    public record ReplaceInput(@Size(max = 500) String message) {}

    public record ShoppingInput(@NotBlank @Size(max = 100) String name, @DecimalMin("1") @DecimalMax("100000") Double grams) {}

    public record DoneInput(boolean done) {}

    public record PrefsInput(@Size(max = 500) String dislikes, @Size(max = 500) String likes) {}

    private final PlanRepository plans;
    private final PlanAi ai;
    private final ProfileAccess access;
    private final ProfileRepository profiles;
    private final MealSlotRepository slots;
    private final TargetService targets;
    private final DiaryController diary;
    private final AiUsage usage;
    private final NyamProperties props;
    private final FridgeService fridge;

    public PlanController(PlanRepository plans, PlanAi ai, ProfileAccess access, ProfileRepository profiles,
            MealSlotRepository slots, TargetService targets, DiaryController diary, AiUsage usage,
            NyamProperties props, FridgeService fridge) {
        this.fridge = fridge;
        this.plans = plans;
        this.ai = ai;
        this.access = access;
        this.profiles = profiles;
        this.slots = slots;
        this.targets = targets;
        this.diary = diary;
        this.usage = usage;
        this.props = props;
    }

    // --- the plan -----------------------------------------------------------------------------------------------

    @GetMapping("/api/plan")
    public PlanView plan(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) LocalDate from,
            @RequestParam(defaultValue = "7") int days) {
        LocalDate start = from == null ? today() : from;
        LocalDate end = start.plusDays(Math.max(1, Math.min(days, 31)) - 1);
        var family = familyProfiles(user);
        var items = plans.items(user.familyId(), start, end);
        return new PlanView(start, end, items.stream().map(i -> view(i, family)).toList(), checks(items, family),
                plans.shopping(user.familyId()), plans.lastJob(user.familyId()).orElse(null));
    }

    @GetMapping("/api/plan/job")
    public PlanRepository.Job job(@AuthenticationPrincipal AuthUser user) {
        return plans.lastJob(user.familyId()).orElse(null);
    }

    /** 2–3 dishes for one meal from what is at home, with each eater's portion from what is left of their day. */
    @PostMapping("/api/plan/now")
    public NowView now(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) List<MultipartFile> photo,
            @RequestParam(required = false) String message, @RequestParam List<UUID> profileIds,
            @RequestParam String meal, @RequestParam(required = false) LocalDate day) throws IOException {
        requireAi();
        LocalDate d = day == null ? today() : day;
        var eaters = eaters(user, profileIds);
        var images = images(photo);
        var home = fridge.items(user.familyId());
        if (images.isEmpty() && blank(message) && home.isEmpty()) {
            throw ApiException.bad("nothing_to_plan");
        }
        Map<UUID, Double> left = new LinkedHashMap<>();
        for (Profile p : eaters) {
            var t = targets.on(p, d);
            double eaten = diary.day(user, p.id(), d).totals().kcal();
            left.put(p.id(), Portions.leftForNow(t.kcal(), eaten, keys(p), meal));
        }
        String question = nowQuestion(user, eaters, d, meal, left, message, !images.isEmpty(), home);
        PlanAi.Now r = usage.as(user.id(), "plan", () -> ai.now(images, question));
        if (r.offTopic()) {
            usage.offTopic(user.id(), "plan");
            return new NowView(List.of(), List.of(), blankToNull(r.comment()));
        }
        List<DishView> dishes = new ArrayList<>();
        for (var found : r.dishes() == null ? List.<PlanAi.Dish>of() : r.dishes()) {
            if (found == null || blank(found.name()) || found.kcal100() <= 0) {
                continue;
            }
            var dish = fromFridge(found, home);
            List<PortionView> portions = eaters.stream()
                    .map(p -> new PortionView(p.id(), p.name(), Portions.gramsFor(dish.kcal100(), left.get(p.id())),
                            null))
                    .toList();
            dishes.add(dishView(dish, portions));
        }
        return new NowView(dishes, r.home() == null ? List.of() : r.home(), blankToNull(r.comment()));
    }

    /** A dish from "cook now" put into the plan (the person may have changed the grams). */
    @PostMapping("/api/plan/items")
    public ItemView add(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ItemInput in) {
        meal(in.meal());
        Map<UUID, Integer> portions = new LinkedHashMap<>();
        for (var p : in.portions()) {
            access.read(user, p.profileId());
            portions.put(p.profileId(), (int) Math.round(p.grams()));
        }
        UUID id = plans.insert(user.familyId(), in.day(), in.meal(), in.dish(), portions, user.id());
        return view(plans.item(user.familyId(), id).orElseThrow(), familyProfiles(user));
    }

    @DeleteMapping("/api/plan/items/{id}")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        plans.delete(user.familyId(), id);
    }

    @PutMapping("/api/plan/items/{id}/portions/{profileId}")
    public ItemView grams(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID profileId,
            @Valid @RequestBody GramsInput in) {
        plans.item(user.familyId(), id).orElseThrow(ApiException::notFound);
        access.read(user, profileId);
        plans.setGrams(id, profileId, Math.round(in.grams()));
        return view(plans.item(user.familyId(), id).orElseThrow(), familyProfiles(user));
    }

    /** The planned portion into the person's diary, in the plan's meal (or their first one if they lack it). */
    @PostMapping("/api/plan/items/{id}/eaten")
    public ItemView eaten(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody EatenInput in) {
        var item = plans.item(user.familyId(), id).orElseThrow(ApiException::notFound);
        var portion = item.portions().stream().filter(p -> p.profileId().equals(in.profileId())).findFirst()
                .orElseThrow(() -> ApiException.bad("not_an_eater"));
        if (portion.entryId() != null) {
            throw ApiException.bad("already_eaten");
        }
        Profile p = access.write(user, in.profileId());
        double grams = in.grams() == null ? portion.grams() : in.grams();
        LocalDate day = item.day().isAfter(today()) ? today() : item.day();
        var estimate = new DiaryController.Estimate(PlanRepository.cut(item.name(), 200), Math.min(950, item.kcal()),
                Math.min(100, item.protein()), Math.min(100, item.fat()), Math.min(100, item.carbs()),
                Math.min(100, item.sugar()), Math.min(100, item.fiber()), Math.min(100, item.salt()));
        UUID entry = diary.insertEntry(user, p.id(), new DiaryController.EntryInput(day, null,
                mealOf(p, item.meal()), EntrySource.RECIPE, null, null, null,
                List.of(new DiaryController.ItemInput(null, estimate, grams))));
        if (in.grams() != null) {
            plans.setGrams(id, p.id(), Math.round(grams));
        }
        plans.eaten(id, p.id(), entry);
        List<String> ranOut = List.of();
        if (item.portions().stream().noneMatch(x -> x.entryId() != null)) {
            // the first to eat it: the pot was cooked, its ingredients come off the fridge (once per dish)
            ranOut = fridge.cook(user.familyId(), item.ingredients().stream()
                    .map(i -> new Fridge.Use(i.fridgeId(), i.name(), i.grams())).toList());
        }
        return view(plans.item(user.familyId(), id).orElseThrow(), familyProfiles(user), ranOut);
    }

    /** Another dish for the same meal and eaters (with a wish: «без рыбы», «что-то быстрое»). */
    @PostMapping("/api/plan/items/{id}/replace")
    public ItemView replace(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody ReplaceInput in) {
        requireAi();
        var item = plans.item(user.familyId(), id).orElseThrow(ApiException::notFound);
        if (item.portions().stream().anyMatch(p -> p.entryId() != null)) {
            throw ApiException.bad("already_eaten");
        }
        var eaters = item.portions().stream().map(p -> access.read(user, p.profileId())).toList();
        Map<UUID, Double> perMeal = new LinkedHashMap<>();
        for (Profile p : eaters) {
            perMeal.put(p.id(), targets.on(p, item.day()).kcal() * Portions.share(keys(p), item.meal()));
        }
        String wish = "Нужно другое блюдо вместо «" + item.name() + "»." + (blank(in.message()) ? ""
                : " Пожелание: " + in.message().strip());
        var home = fridge.items(user.familyId());
        String question = nowQuestion(user, eaters, item.day(), item.meal(), perMeal, wish, false, home);
        PlanAi.Now r = usage.as(user.id(), "plan", () -> ai.now(List.of(), question));
        var dish = fromFridge((r.dishes() == null ? List.<PlanAi.Dish>of() : r.dishes()).stream()
                .filter(d -> d != null && !blank(d.name()) && d.kcal100() > 0
                        && !Portions.key(d.name()).equals(Portions.key(item.name())))
                .findFirst().orElseThrow(() -> new ApiException(HttpStatus.BAD_GATEWAY, "ai_failed")), home);
        Map<UUID, Integer> portions = new LinkedHashMap<>();
        for (Profile p : eaters) {
            Integer g = Portions.gramsFor(dish.kcal100(), perMeal.get(p.id()));
            portions.put(p.id(), g == null ? Portions.MIN_G : g);
        }
        plans.delete(user.familyId(), id);
        UUID fresh = plans.insert(user.familyId(), item.day(), item.meal(), dish, portions, user.id());
        return view(plans.item(user.familyId(), fresh).orElseThrow(), familyProfiles(user));
    }

    // --- the week -----------------------------------------------------------------------------------------------

    /**
     * Starts a week's menu in the background (a minute or two): the app polls /api/plan/job. The new menu replaces
     * dishes of those days and meals nobody has eaten yet, and its shopping list replaces the old list.
     */
    @PostMapping("/api/plan/week")
    public PlanRepository.Job week(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) List<MultipartFile> photo,
            @RequestParam(required = false) String message, @RequestParam List<UUID> profileIds,
            @RequestParam List<String> meals, @RequestParam(required = false) LocalDate from,
            @RequestParam(defaultValue = "7") int days) throws IOException {
        requireAi();
        var last = plans.lastJob(user.familyId());
        if (last.isPresent() && "RUNNING".equals(last.get().status())) {
            throw new ApiException(HttpStatus.CONFLICT, "plan_running");
        }
        var eaters = eaters(user, profileIds);
        List<String> wanted = MEALS.stream().filter(meals::contains).toList();
        if (wanted.isEmpty()) {
            throw ApiException.bad("unknown_meal");
        }
        int n = Math.max(1, Math.min(days, 7));
        LocalDate start = from == null ? today() : from;
        var images = images(photo);
        var home = fridge.items(user.familyId());
        String question = weekQuestion(user, eaters, start, n, wanted, message, !images.isEmpty(), home);
        UUID job = plans.startJob(user.familyId(), user.id());
        Thread.ofVirtual().name("plan-week-" + job).start(() -> {
            try {
                PlanAi.Week r = usage.as(user.id(), "plan_week", () -> ai.week(images, question));
                if (r.offTopic()) {
                    usage.offTopic(user.id(), "plan_week");
                    plans.finishJob(job, "off_topic", blankToNull(r.comment()));
                    return;
                }
                saveWeek(user, eaters, start, n, wanted, r, home);
                plans.finishJob(job, null, blankToNull(r.comment()));
            } catch (ApiException e) {
                plans.finishJob(job, e.code(), null);
            } catch (RuntimeException e) {
                log.warn("Week plan failed", e);
                plans.finishJob(job, "ai_failed", null);
            }
        });
        return plans.lastJob(user.familyId()).orElseThrow();
    }

    void saveWeek(AuthUser user, List<Profile> eaters, LocalDate start, int days, List<String> meals,
            PlanAi.Week r, List<Fridge.Item> home) {
        LocalDate end = start.plusDays(days - 1);
        plans.clear(user.familyId(), start, end, meals);
        var seen = new java.util.HashSet<String>();
        List<Portions.Cooked> cooked = new ArrayList<>();
        for (var m : r.meals() == null ? List.<PlanAi.WeekMeal>of() : r.meals()) {
            if (m == null || m.dish() == null || blank(m.dish().name()) || m.dish().kcal100() <= 0
                    || m.day() < 1 || m.day() > days || !meals.contains(m.meal())
                    || !seen.add(m.day() + "/" + m.meal())) {
                continue;
            }
            LocalDate day = start.plusDays(m.day() - 1);
            var dish = fromFridge(m.dish(), home);
            var who = named(eaters, m.eaters());
            Map<UUID, Integer> portions = new LinkedHashMap<>();
            for (Profile p : who) {
                Integer g = Portions.planned(dish.kcal100(), targets.on(p, day).kcal(), keys(p), m.meal());
                portions.put(p.id(), g == null ? Portions.MIN_G : g);
            }
            plans.insert(user.familyId(), day, m.meal(), dish, portions, user.id());
            cooked.add(new Portions.Cooked(PlanRepository.ingredients(dish), PlanRepository.yieldOf(dish),
                    portions.values().stream().mapToInt(Integer::intValue).sum()));
        }
        plans.replaceShopping(user.familyId(), Portions.shopping(cooked, home(r.home(), r.meals(), home)));
    }

    /** The planner's fridge refs (f1, f2…) turned into the items' ids; a ref that names nothing is dropped. */
    static PlanAi.Dish fromFridge(PlanAi.Dish d, List<Fridge.Item> home) {
        if (d.ingredients() == null) {
            return d;
        }
        var ingredients = d.ingredients().stream().map(i -> {
            if (i == null) {
                return null;
            }
            UUID id = Fridge.ref(home, i.fridge());
            return new PlanAi.Ingredient(i.name(), i.grams(), i.atHome() || id != null, id == null ? "" : id.toString());
        }).toList();
        return new PlanAi.Dish(d.name(), d.kcal100(), d.protein100(), d.fat100(), d.carbs100(), d.sugar100(),
                d.fiber100(), d.salt100(), ingredients, d.yieldGrams(), d.why());
    }

    static List<Portions.Home> home(List<PlanAi.HomeItem> seen, List<PlanAi.WeekMeal> meals,
            List<Fridge.Item> fridge) {
        List<Portions.Home> out = new ArrayList<>();
        for (Fridge.Item i : fridge) {
            out.add(new Portions.Home(i.name(), Fridge.gramsOf(i)));
        }
        var known = new java.util.HashSet<>(out.stream().map(h -> Portions.key(h.name())).toList());
        for (var h : home(seen, meals)) {
            if (known.add(Portions.key(h.name()))) {
                out.add(h);
            }
        }
        return out;
    }

    /** At home: what the photos showed (with grams when known) and every ingredient the planner marked as at home. */
    static List<Portions.Home> home(List<PlanAi.HomeItem> seen, List<PlanAi.WeekMeal> meals) {
        List<Portions.Home> out = new ArrayList<>();
        for (var h : seen == null ? List.<PlanAi.HomeItem>of() : seen) {
            if (h != null && !blank(h.name())) {
                out.add(new Portions.Home(h.name(), h.grams() > 0 ? h.grams() : null));
            }
        }
        for (var m : meals == null ? List.<PlanAi.WeekMeal>of() : meals) {
            if (m == null || m.dish() == null || m.dish().ingredients() == null) {
                continue;
            }
            for (var i : m.dish().ingredients()) {
                if (i != null && i.atHome() && !blank(i.name())
                        && out.stream().noneMatch(h -> Portions.key(h.name()).equals(Portions.key(i.name())))) {
                    out.add(new Portions.Home(i.name(), null));
                }
            }
        }
        return out;
    }

    /** The planner's names to profiles; nobody recognised means everyone planned. */
    static List<Profile> named(List<Profile> eaters, List<String> names) {
        if (names == null || names.isEmpty()) {
            return eaters;
        }
        var keys = names.stream().filter(n -> n != null).map(Portions::key).toList();
        var who = eaters.stream().filter(p -> keys.contains(Portions.key(p.name()))).toList();
        return who.isEmpty() ? eaters : who;
    }

    // --- shopping -----------------------------------------------------------------------------------------------

    @PostMapping("/api/shopping")
    public List<PlanRepository.ShoppingItem> addShopping(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody ShoppingInput in) {
        plans.addShopping(user.familyId(), in.name().strip(), in.grams());
        return plans.shopping(user.familyId());
    }

    @PutMapping("/api/shopping/{id}")
    public List<PlanRepository.ShoppingItem> done(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @RequestBody DoneInput in) {
        plans.setDone(user.familyId(), id, in.done());
        return plans.shopping(user.familyId());
    }

    @DeleteMapping("/api/shopping/{id}")
    public List<PlanRepository.ShoppingItem> deleteShopping(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID id) {
        plans.deleteShopping(user.familyId(), id);
        return plans.shopping(user.familyId());
    }

    @DeleteMapping("/api/shopping")
    public List<PlanRepository.ShoppingItem> clearDone(@AuthenticationPrincipal AuthUser user) {
        plans.clearDone(user.familyId());
        return plans.shopping(user.familyId());
    }

    // --- likes and dislikes -------------------------------------------------------------------------------------

    @GetMapping("/api/profiles/{id}/prefs")
    public PlanRepository.Prefs prefs(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        access.read(user, id);
        return plans.prefs(id);
    }

    @PutMapping("/api/profiles/{id}/prefs")
    public PlanRepository.Prefs setPrefs(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody PrefsInput in) {
        access.write(user, id);
        plans.setPrefs(id, new PlanRepository.Prefs(in.dislikes() == null ? "" : in.dislikes().strip(),
                in.likes() == null ? "" : in.likes().strip()));
        return plans.prefs(id);
    }

    // --- what the model is told ---------------------------------------------------------------------------------

    private String people(AuthUser user, List<Profile> eaters, LocalDate day) {
        var s = new StringBuilder("Люди:\n");
        for (Profile p : eaters) {
            var t = targets.on(p, day);
            var prefs = plans.prefs(p.id());
            s.append(String.format(Locale.ROOT, "- %s: %d лет, %s; норма %d ккал, белок %.0f г",
                    p.name(), p.ageOn(day), p.sex() == eu.psapps.nyam.nutrition.Sex.FEMALE ? "ж" : "м", t.kcal(),
                    t.proteinG()));
            if (t.notes().contains(eu.psapps.nyam.nutrition.TargetCalculator.NOTE_BREASTFEEDING)) {
                s.append("; кормит грудью");
            }
            if (!prefs.dislikes().isBlank()) {
                s.append("; не ест / аллергия: ").append(prefs.dislikes());
            }
            if (!prefs.likes().isBlank()) {
                s.append("; любит: ").append(prefs.likes());
            }
            s.append('\n');
        }
        var often = plans.frequent(user.familyId(), day.minusDays(30), 30);
        if (!often.isEmpty()) {
            s.append("Часто едят: ").append(String.join(", ", often)).append(".\n");
        }
        return s.toString();
    }

    String nowQuestion(AuthUser user, List<Profile> eaters, LocalDate day, String meal, Map<UUID, Double> kcal,
            String message, boolean photos, List<Fridge.Item> home) {
        var s = new StringBuilder();
        s.append("Что приготовить на ").append(mealName(meal)).append(" ").append(day).append(".\n");
        s.append(people(user, eaters, day));
        s.append("Сколько энергии этот приём должен дать каждому (порции считает приложение): ");
        s.append(String.join(", ", eaters.stream().map(p -> p.name() + " ≈ " + Math.round(kcal.get(p.id()))
                + " ккал").toList())).append(".\n");
        fridgeText(s, home);
        if (photos) {
            s.append("На фото — что есть дома (холодильник, полки).\n");
        }
        if (!blank(message)) {
            s.append("Человек пишет: ").append(message.strip()).append('\n');
        }
        return s.toString();
    }

    String weekQuestion(AuthUser user, List<Profile> eaters, LocalDate start, int days, List<String> meals,
            String message, boolean photos, List<Fridge.Item> home) {
        var s = new StringBuilder("Составь меню.\nДни:\n");
        for (int i = 0; i < days; i++) {
            LocalDate d = start.plusDays(i);
            s.append(i + 1).append(". ").append(d.getDayOfWeek().getDisplayName(TextStyle.SHORT,
                    Locale.forLanguageTag("ru"))).append(' ').append(d).append('\n');
        }
        s.append("Приёмы пищи: ").append(String.join(", ", meals.stream().map(m -> m + " = " + mealName(m))
                .toList())).append(".\n");
        s.append(people(user, eaters, start));
        fridgeText(s, home);
        if (photos) {
            s.append("На фото — что есть дома (холодильник, полки): это в первую очередь.\n");
        }
        if (!blank(message)) {
            s.append("Пожелания: ").append(message.strip()).append('\n');
        }
        return s.toString();
    }

    private void fridgeText(StringBuilder s, List<Fridge.Item> home) {
        if (!home.isEmpty()) {
            s.append("Холодильник (что есть дома; сначала то, что скоро испортится):\n")
                    .append(Fridge.lines(home, today()));
        }
    }

    static String mealName(String meal) {
        return switch (meal) {
            case "BREAKFAST" -> "завтрак";
            case "LUNCH" -> "обед";
            case "DINNER" -> "ужин";
            case "SNACK" -> "перекус";
            default -> meal;
        };
    }

    // --- views and helpers --------------------------------------------------------------------------------------

    private ItemView view(PlanRepository.Item i, Map<UUID, Profile> family) {
        return view(i, family, null);
    }

    private ItemView view(PlanRepository.Item i, Map<UUID, Profile> family, List<String> ranOut) {
        return new ItemView(i.id(), i.day(), i.meal(), i.name(), i.kcal(), i.protein(), i.fat(), i.carbs(),
                i.fiber(), i.ingredients(), i.yieldGrams(), i.note(), i.portions().stream()
                .map(p -> new PortionView(p.profileId(), family.containsKey(p.profileId())
                        ? family.get(p.profileId()).name() : "?", (int) Math.round(p.grams()), p.entryId()))
                .toList(), ranOut);
    }

    private static DishView dishView(PlanAi.Dish d, List<PortionView> portions) {
        return new DishView(d.name().strip(), d.kcal100(), d.protein100(), d.fat100(), d.carbs100(), d.sugar100(),
                d.fiber100(), d.salt100(), d.ingredients() == null ? List.of() : d.ingredients(),
                PlanRepository.yieldOf(d), blankToNull(d.why()), portions);
    }

    private List<DayCheck> checks(List<PlanRepository.Item> items, Map<UUID, Profile> family) {
        Map<LocalDate, Map<UUID, double[]>> by = new LinkedHashMap<>();
        Map<LocalDate, Map<UUID, Set<String>>> meals = new LinkedHashMap<>();
        for (var i : items) {
            for (var p : i.portions()) {
                by.computeIfAbsent(i.day(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(p.profileId(), k -> new double[1])[0] += p.grams() * i.kcal() / 100;
                meals.computeIfAbsent(i.day(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(p.profileId(), k -> new java.util.HashSet<>()).add(i.meal());
            }
        }
        List<DayCheck> out = new ArrayList<>();
        by.forEach((day, people) -> {
            List<PersonDay> list = new ArrayList<>();
            people.forEach((id, kcal) -> {
                Profile p = family.get(id);
                if (p == null) {
                    return;
                }
                var keys = keys(p);
                double share = meals.get(day).get(id).stream().mapToDouble(m -> Portions.share(keys, m)).sum();
                double expected = targets.on(p, day).kcal() * Math.min(1, share);
                list.add(new PersonDay(id, p.name(), (int) Math.round(kcal[0]), (int) Math.round(expected),
                        Portions.check(kcal[0], expected)));
            });
            out.add(new DayCheck(day, list));
        });
        return out;
    }

    private Map<UUID, Profile> familyProfiles(AuthUser user) {
        Map<UUID, Profile> m = new LinkedHashMap<>();
        profiles.findAll(user.familyId()).forEach(p -> m.put(p.id(), p));
        return m;
    }

    private List<Profile> eaters(AuthUser user, List<UUID> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 12) {
            throw ApiException.bad("no_eaters");
        }
        return ids.stream().distinct().map(id -> access.read(user, id)).toList();
    }

    private List<String> keys(Profile p) {
        return slots.active(p.id()).stream().map(MealSlot::key).toList();
    }

    private String mealOf(Profile p, String meal) {
        var all = slots.all(p.id());
        if (all.containsKey(meal)) {
            return meal;
        }
        return slots.active(p.id()).getFirst().key();
    }

    private static void meal(String meal) {
        if (!MEALS.contains(meal)) {
            throw ApiException.bad("unknown_meal");
        }
    }

    private List<FoodRecognizer.Image> images(List<MultipartFile> photo) throws IOException {
        List<MultipartFile> files = photo == null ? List.of() : photo.stream().filter(f -> !f.isEmpty()).toList();
        if (files.size() > MAX_PHOTOS) {
            throw ApiException.bad("too_many_photos");
        }
        List<FoodRecognizer.Image> out = new ArrayList<>();
        for (MultipartFile f : files) {
            if (f.getContentType() == null || !IMAGE_TYPES.contains(f.getContentType())) {
                throw ApiException.bad("unsupported_image");
            }
            out.add(new FoodRecognizer.Image(f.getBytes(), f.getContentType()));
        }
        return out;
    }

    private void requireAi() {
        if (!ai.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
    }

    private LocalDate today() {
        return LocalDate.now(props.zone());
    }

    static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    static String blankToNull(String s) {
        return blank(s) ? null : s.strip();
    }
}
