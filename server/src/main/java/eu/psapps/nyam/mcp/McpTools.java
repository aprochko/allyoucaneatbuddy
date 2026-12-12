package eu.psapps.nyam.mcp;

import eu.psapps.nyam.assistant.AssistantController;
import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.diary.Amounts;
import eu.psapps.nyam.diary.DiaryController;
import eu.psapps.nyam.diary.DiaryRepository;
import eu.psapps.nyam.diary.EntrySource;
import eu.psapps.nyam.diary.MealSlot;
import eu.psapps.nyam.diary.MealSlotRepository;
import eu.psapps.nyam.diary.QuickController;
import eu.psapps.nyam.food.Food;
import eu.psapps.nyam.food.FoodRepository;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileRepository;
import eu.psapps.nyam.stats.StatsController;
import eu.psapps.nyam.stats.StatsService;
import eu.psapps.nyam.stats.StatsView;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The tools assistants get (docs/mcp.md): read the diary and statistics, log food, water and weight, fix entries.
 * Writes go through the app's own controllers, so the same rules and rights hold. Every result carries the data as
 * JSON for the model and, under {@code _meta["pslink/view"]}, a ready report card for chat apps that draw one
 * (docs/pslink-tz.md); write tools carry a form description in tools/list ({@code _meta["pslink/form"]}).
 */
@Component
public class McpTools {

    /** A mistake the assistant can fix: shown to it as a tool error, not a protocol error. */
    public static class ToolError extends RuntimeException {
        public ToolError(String message) {
            super(message);
        }
    }

    /** {@code data}: what the model reads; {@code view}: the card, or null. */
    public record Result(Object data, Map<String, Object> view) {}

    @FunctionalInterface
    interface Fn {
        Result call(Call c);
    }

    /** One call: who, the arguments, the app's address for links. */
    record Call(AuthUser user, Map<String, Object> args, String base) {}

    public record Tool(String name, String title, String description, Map<String, Object> inputSchema, boolean read,
            boolean destructive, Fn fn) {}

    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final ProfileRepository profiles;
    private final DiaryController diary;
    private final DiaryRepository entries;
    private final StatsController statsApi;
    private final StatsService stats;
    private final MealSlotRepository slots;
    private final FoodRepository foods;
    private final QuickController quick;
    private final JdbcClient jdbc;
    private final List<Tool> tools;

    public McpTools(ProfileRepository profiles, DiaryController diary, DiaryRepository entries,
            StatsController statsApi, StatsService stats, MealSlotRepository slots, FoodRepository foods,
            QuickController quick, JdbcClient jdbc) {
        this.profiles = profiles;
        this.diary = diary;
        this.entries = entries;
        this.statsApi = statsApi;
        this.stats = stats;
        this.slots = slots;
        this.foods = foods;
        this.quick = quick;
        this.jdbc = jdbc;
        this.tools = define();
    }

    public List<Tool> all() {
        return tools;
    }

    public Optional<Tool> find(String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst();
    }

    /** Runs a tool; the app's own refusals come back as tool errors the model can read. */
    public Result run(Tool tool, AuthUser user, Map<String, Object> args, String base) {
        try {
            return tool.fn().call(new Call(user, args, base));
        } catch (ApiException e) {
            throw new ToolError(switch (e.code()) {
                case "forbidden" -> "Not allowed: this person may change only their own diary (parents change all).";
                case "not_found" -> "Not found: check the ids (get_day lists entry_id and item_id).";
                case "unknown_meal" -> "Unknown meal: use a meal key or name from get_overview.";
                case "unknown_food" -> "Unknown food_id: take one from search_foods.";
                case "future_day" -> "That day is in the future.";
                default -> "Refused: " + e.code();
            });
        }
    }

    // ------------------------------------------------------------------------------------------------ definitions

    private static final String PROFILE = "Whose diary: a person's name or profile id from get_overview. Default: the "
            + "caller's own profile.";
    private static final String DATE = "Local day 'YYYY-MM-DD', 'today' or 'yesterday'. Default: today.";
    private static final String MEAL = "Meal key or name from get_overview (e.g. 'Завтрак', 'LUNCH'). Default: the "
            + "meal of the current time of day.";

    private List<Tool> define() {
        List<Tool> t = new ArrayList<>();
        t.add(new Tool("get_overview", "Семья сегодня",
                "Call first. Current local time and day, who the caller is, the people this assistant may see — only the "
                        + "caller, or the whole family if the caller chose so in the app (scope: own | family) — (profile id, name, "
                        + "age, whether the caller may change their diary, their meals in order with keys) and each one's "
                        + "today: kcal, protein, water against targets.",
                schema(Map.of()), true, false, this::overview));
        t.add(new Tool("get_day", "Дневник за день",
                "One person's day: every meal with its entries (entry_id, time) and items (item_id, name, grams, "
                        + "kcal, protein, fat, carbs), totals against the day's targets, water.",
                schema(props("profile", str(PROFILE), "date", str(DATE))), true, false, this::day));
        t.add(new Tool("get_stats", "Статистика",
                "Per-day intake for the last N days (today included, marked incomplete): kcal, macros, fiber, water "
                        + "against targets; averages over full days and the previous period; how many days hit the "
                        + "targets; logging streak; meals; top sources of kcal, sugar, fiber, protein; weight.",
                schema(props("profile", str(PROFILE), "days", Map.of("type", "integer", "minimum", 1, "maximum", 90,
                        "description", "Days back, default 7"))), true, false, this::statsTool));
        t.add(new Tool("search_foods", "Найти продукт",
                "Search the food database by name (typos are fine). Values per 100 g. Use the food_id in log_food.",
                schema(props("query", str("Name, in Russian or as eaten"), "limit",
                        Map.of("type", "integer", "minimum", 1, "maximum", 30)), "query"), true, false, this::search));
        t.add(new Tool("list_frequent", "Обычно ест",
                "Foods a person logged most often in the last 60 days (optionally in one meal) with the usual "
                        + "portion: for «как обычно», «то же, что вчера».",
                schema(props("profile", str(PROFILE), "meal", str(MEAL + " Omit for all meals."))), true, false,
                this::frequent));
        t.add(new Tool("log_food", "Записать еду",
                "Log what someone ate as one entry of a meal. Each item: food_id from search_foods, or a name with "
                        + "your estimate per 100 g (kcal, protein, fat, carbs; sugar, fiber, salt if known) — from a "
                        + "photo or words, split a dish into its parts. A name alone is matched to the database. "
                        + "Grams are the eaten portion. Say what will be logged before calling.",
                schema(props("profile", str(PROFILE), "date", str(DATE), "meal", str(MEAL),
                        "time", str("Local time 'HH:MM' it was eaten. Default: now (today) or the meal's start."),
                        "note", str("Optional note, up to 500 characters"),
                        "items", Map.of("type", "array", "minItems", 1, "maxItems", 50, "items", schema(props(
                                "food_id", str("From search_foods"), "name", str("What it is, in Russian"),
                                "grams", Map.of("type", "number", "exclusiveMinimum", 0, "maximum", 5000),
                                "kcal", num("kcal per 100 g"), "protein", num("g per 100 g"),
                                "fat", num("g per 100 g"), "carbs", num("g per 100 g"), "sugar", num("g per 100 g"),
                                "fiber", num("g per 100 g"), "salt", num("g per 100 g")), "grams"))), "items"),
                false, false, this::logFood));
        t.add(new Tool("set_grams", "Изменить порцию",
                "Change the grams of one logged item (ids from get_day); its kcal and nutrients scale.",
                schema(props("entry_id", str("From get_day"), "item_id", str("From get_day"),
                        "grams", Map.of("type", "number", "exclusiveMinimum", 0, "maximum", 5000)),
                        "entry_id", "item_id", "grams"), false, true, this::setGrams));
        t.add(new Tool("move_entry", "Перенести в другой приём",
                "Move a whole entry to another meal of its day.",
                schema(props("entry_id", str("From get_day"), "meal", str("Meal key or name of that person")),
                        "entry_id", "meal"), false, true, this::move));
        t.add(new Tool("delete_item", "Удалить продукт",
                "Remove one item from an entry (ids from get_day). Ask the user first.",
                schema(props("entry_id", str("From get_day"), "item_id", str("From get_day")), "entry_id", "item_id"),
                false, true, this::deleteItem));
        t.add(new Tool("delete_entry", "Удалить запись",
                "Remove a whole entry with all its items (entry_id from get_day). Ask the user first.",
                schema(props("entry_id", str("From get_day")), "entry_id"), false, true, this::deleteEntry));
        t.add(new Tool("log_water", "Вода", "Log a glass of water (or any drink without calories) in ml.",
                schema(props("profile", str(PROFILE), "ml", Map.of("type", "integer", "minimum", 50, "maximum", 2000),
                        "date", str(DATE)), "ml"), false, false, this::water));
        t.add(new Tool("log_weight", "Вес", "Record a weighing in kg (the newest one also updates the targets).",
                schema(props("profile", str(PROFILE), "kg", Map.of("type", "number", "minimum", 20, "maximum", 300),
                        "date", str(DATE)), "kg"), false, false, this::weight));
        return List.copyOf(t);
    }

    /** The form a chat app shows instead of a bare confirmation for a write (docs/pslink-tz.md, «Формы»). */
    public Map<String, Object> form(String tool, AuthUser user) {
        List<Map<String, Object>> people = new ArrayList<>();
        Map<String, Object> mealsBy = new LinkedHashMap<>();
        for (Profile p : visible(user)) {
            if (!editable(user, p)) {
                continue;
            }
            people.add(m("value", p.name(), "label", p.name()));
            mealsBy.put(p.name(), slots.active(p.id()).stream()
                    .map(s -> m("value", s.key(), "label", AssistantController.mealName(s))).toList());
        }
        // every meal any of these people has, for forms that do not say whose entry it is
        Map<String, Map<String, Object>> anyMeal = new LinkedHashMap<>();
        mealsBy.values().forEach(v -> ((List<?>) v).forEach(o -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> opt = (Map<String, Object>) o;
            anyMeal.putIfAbsent((String) opt.get("value"), opt);
        }));
        Map<String, Object> profile = m("key", "profile", "label", "Кто", "widget", "choice", "options", people);
        return switch (tool) {
            case "log_food" -> m("title", "Записать еду", "submit", "Записать", "fields", List.of(
                    profile,
                    m("key", "meal", "label", "Приём пищи", "widget", "choice", "optionsBy",
                            m("field", "profile", "options", mealsBy)),
                    m("key", "date", "label", "День", "widget", "date"),
                    m("key", "time", "label", "Время", "widget", "time", "advanced", true),
                    m("key", "items", "label", "Что съел", "widget", "rows", "min", 1, "fields", List.of(
                            m("key", "name", "label", "Продукт", "widget", "text"),
                            m("key", "grams", "label", "Граммы", "widget", "number", "unit", "г", "step", 10,
                                    "min", 1, "max", 5000),
                            m("key", "kcal", "label", "ккал на 100 г", "widget", "number", "advanced", true),
                            m("key", "protein", "label", "Белки на 100 г", "widget", "number", "unit", "г",
                                    "advanced", true),
                            m("key", "fat", "label", "Жиры на 100 г", "widget", "number", "unit", "г",
                                    "advanced", true),
                            m("key", "carbs", "label", "Углеводы на 100 г", "widget", "number", "unit", "г",
                                    "advanced", true),
                            m("key", "food_id", "widget", "hidden"))),
                    m("key", "note", "label", "Заметка", "widget", "text", "advanced", true)),
                    "total", m("label", "Итого", "unit", "ккал", "sum", "items", "formula", "grams*kcal/100"));
            case "set_grams" -> m("title", "Изменить порцию", "submit", "Сохранить", "fields", List.of(
                    m("key", "grams", "label", "Граммы", "widget", "number", "unit", "г", "step", 10, "min", 1,
                            "max", 5000),
                    m("key", "entry_id", "widget", "hidden"), m("key", "item_id", "widget", "hidden")));
            case "move_entry" -> m("title", "Перенести запись", "submit", "Перенести", "fields", List.of(
                    m("key", "meal", "label", "В приём", "widget", "choice", "options", List.copyOf(anyMeal.values())),
                    m("key", "entry_id", "widget", "hidden")));
            case "log_water" -> m("title", "Вода", "submit", "Записать", "fields", List.of(profile,
                    m("key", "ml", "label", "Сколько", "widget", "number", "unit", "мл", "step", 50, "min", 50,
                            "max", 2000, "presets", List.of(200, 250, 330, 500)),
                    m("key", "date", "label", "День", "widget", "date", "advanced", true)));
            case "log_weight" -> m("title", "Вес", "submit", "Записать", "fields", List.of(profile,
                    m("key", "kg", "label", "Вес", "widget", "number", "unit", "кг", "step", 0.1, "min", 20,
                            "max", 300),
                    m("key", "date", "label", "День", "widget", "date", "advanced", true)));
            case "delete_item", "delete_entry" -> m("title", "Удалить", "submit", "Удалить", "danger", true,
                    "fields", List.of(m("key", "entry_id", "widget", "hidden"), m("key", "item_id", "widget",
                            "hidden")));
            default -> null;
        };
    }

    // ------------------------------------------------------------------------------------------------ read tools

    private Result overview(Call c) {
        LocalDate today = stats.today();
        LocalDateTime now = LocalDateTime.now(zone());
        boolean family = family(c.user());
        var seen = visible(c.user()).stream().map(Profile::id).collect(java.util.stream.Collectors.toSet());
        var members = statsApi.overview(c.user(), today).stream().filter(mem -> seen.contains(mem.profileId())).toList();
        List<Map<String, Object>> people = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (var mem : members) {
            Profile p = profiles.findById(mem.profileId()).orElseThrow();
            people.add(m("profile_id", p.id(), "name", p.name(), "age", mem.age(), "is_caller", mem.self(),
                    "may_edit", editable(c.user(), p),
                    "meals", slots.active(p.id()).stream().map(s -> m("key", s.key(), "name",
                            AssistantController.mealName(s), "starts_at", s.startsAt() == null ? null
                                    : s.startsAt().format(HM))).toList(),
                    "today", m("kcal", r0(mem.kcal()), "target_kcal", mem.targetKcal(), "protein_g",
                            r0(mem.protein()), "target_protein_g", r0(mem.targetProtein()), "water_ml", mem.waterMl(),
                            "target_water_ml", mem.targetWaterMl(), "last_logged_at", mem.lastAt(),
                            "logging_streak_days", mem.streak())));
            rows.add(m("title", p.name(), "subtitle", mem.logged()
                            ? n(mem.kcal()) + " из " + n(mem.targetKcal()) + " ккал · вода " + liters(mem.waterMl())
                            : "сегодня ещё ничего",
                    "trailing", mem.lastAt() == null ? null : mem.lastAt(),
                    "progress", m("value", r0(mem.kcal()), "target", mem.targetKcal(), "color", "kcal"),
                    "link", c.base() + "/"));
        }
        var data = m("now", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), "today", today,
                "weekday", today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                "time_zone", zone().getId(), "caller", m("name", c.user().name(), "is_parent", c.user().isAdmin()),
                "scope", family ? "family" : "own", "people", people);
        return new Result(data, view(family ? "Семья сегодня" : "Сегодня", dayTitle(today),
                c.base() + (family ? "/family" : "/"),
                List.of(m("type", "list", "sections", List.of(m("items", rows))))));
    }

    private Result day(Call c) {
        Profile p = profile(c);
        LocalDate d = date(c.args());
        return dayResult(c, p, d, null);
    }

    /** The day as data and card; {@code heading} replaces the card's title (after a write). */
    private Result dayResult(Call c, Profile p, LocalDate d, String heading) {
        var v = diary.day(c.user(), p.id(), d);
        int water = statsApi.water(c.user(), p.id(), d).ml();
        var t = v.targets();
        List<Map<String, Object>> meals = new ArrayList<>();
        List<Map<String, Object>> sections = new ArrayList<>();
        for (MealSlot s : v.meals()) {
            var es = v.entries().stream().filter(e -> e.meal().equals(s.key())).toList();
            double kcal = es.stream().flatMap(e -> e.items().stream()).mapToDouble(i -> i.amounts().kcal()).sum();
            meals.add(m("key", s.key(), "name", AssistantController.mealName(s), "kcal", r0(kcal), "entries",
                    es.stream().map(e -> m("entry_id", e.id(), "time", time(e), "note", e.note(), "items",
                            e.items().stream().map(i -> m("item_id", i.id(), "name", i.name(), "grams",
                                    r1(i.grams()), "kcal", r0(i.amounts().kcal()), "protein", r1(i.amounts().protein()),
                                    "fat", r1(i.amounts().fat()), "carbs", r1(i.amounts().carbs()))).toList()))
                            .toList()));
            if (es.isEmpty()) {
                continue;
            }
            List<Map<String, Object>> items = new ArrayList<>();
            for (var e : es) {
                for (var i : e.items()) {
                    items.add(m("title", i.name(), "subtitle", n(i.grams()) + " г · " + time(e), "trailing",
                            n(i.amounts().kcal()) + " ккал", "ref", m("entry_id", e.id(), "item_id", i.id())));
                }
            }
            sections.add(m("title", AssistantController.mealName(s), "trailing", n(kcal) + " ккал", "items", items));
        }
        Amounts tot = v.totals();
        var data = m("profile", p.name(), "profile_id", p.id(), "date", d, "meals", meals,
                "totals", m("kcal", r0(tot.kcal()), "protein", r1(tot.protein()), "fat", r1(tot.fat()), "carbs",
                        r1(tot.carbs()), "fiber", r1(tot.fiber()), "sugar", r1(tot.sugar()), "salt", r1(tot.salt())),
                "targets", m("kcal", t.kcal(), "protein", r0(t.proteinG()), "fat", r0(t.fatG()), "carbs",
                        r0(t.carbsG()), "fiber", r0(t.fiberG()), "free_sugar_max", r0(t.freeSugarMaxG()), "salt_max",
                        r1(t.saltMaxG()), "water_ml", t.waterMl()),
                "water_ml", water);
        List<Map<String, Object>> blocks = new ArrayList<>();
        blocks.add(m("type", "progress", "items", List.of(
                bar("Калории", tot.kcal(), t.kcal(), "ккал", "kcal"),
                bar("Белки", tot.protein(), t.proteinG(), "г", "protein"),
                bar("Жиры", tot.fat(), t.fatG(), "г", "fat"),
                bar("Углеводы", tot.carbs(), t.carbsG(), "г", "carbs"),
                bar("Клетчатка", tot.fiber(), t.fiberG(), "г", "fiber"),
                bar("Вода", water, t.waterMl(), "мл", "water"))));
        if (sections.isEmpty()) {
            blocks.add(m("type", "text", "text", "Пока ничего не записано."));
        } else {
            blocks.add(m("type", "list", "sections", sections));
        }
        String title = heading != null ? heading : p.name() + " · " + relative(d);
        return new Result(data, view(title, heading != null ? p.name() + " · " + relative(d) : dayTitle(d),
                c.base() + "/?day=" + d, blocks));
    }

    private Result statsTool(Call c) {
        Profile p = profile(c);
        int days = intArg(c.args(), "days", 7, 1, 90);
        LocalDate to = stats.today();
        StatsView s = stats.stats(c.user(), p, to.minusDays(days - 1), to);
        List<Map<String, Object>> perDay = new ArrayList<>();
        List<Map<String, Object>> bars = new ArrayList<>();
        for (var d : s.days()) {
            perDay.add(m("date", d.date(), "complete", !d.date().equals(to), "logged", d.logged(), "full", d.full(),
                    "kcal", r0(d.kcal()), "target_kcal", d.target().kcal(), "protein", r0(d.protein()),
                    "fat", r0(d.fat()), "carbs", r0(d.carbs()), "fiber", r0(d.fiber()), "sugar", r0(d.sugar()),
                    "water_ml", d.waterMl(), "first_at", d.firstAt(), "last_at", d.lastAt()));
            bars.add(m("label", days <= 14 ? d.date().getDayOfWeek().getDisplayName(TextStyle.SHORT, RU) + " "
                            + d.date().getDayOfMonth() : d.date().getDayOfMonth() + "." + d.date().getMonthValue(),
                    "value", r0(d.kcal()), "target", d.target().kcal(),
                    "state", !d.logged() ? "empty" : !d.full() ? "partial" : d.kcalHit() ? "hit"
                            : d.kcal() > d.target().kcal() ? "over" : "under"));
        }
        var a = s.avg();
        var data = new LinkedHashMap<String, Object>(m("profile", p.name(), "from", s.from(), "to", s.to(),
                "days", perDay, "logged_days", s.loggedDays(), "full_days", s.fullDays(),
                "average_full_days", a == null ? null : m("kcal", r0(a.kcal()), "protein", r0(a.protein()),
                        "fat", r0(a.fat()), "carbs", r0(a.carbs()), "fiber", r0(a.fiber()), "sugar", r0(a.sugar()),
                        "salt", r1(a.salt()), "water_ml", a.waterMl()),
                "previous_period_average", s.prev() == null ? null : m("kcal", r0(s.prev().kcal()), "protein",
                        r0(s.prev().protein()), "full_days", s.prevFullDays()),
                "target", a == null ? null : a.target(),
                "days_hit", s.hit(), "streak", s.streak(),
                "meals", s.meals(), "top_sources", s.top(), "goal", s.goal()));
        if (!s.weightHidden()) {
            data.put("weights", s.weights());
            data.put("target_weight_kg", s.targetWeightKg());
        }
        List<Map<String, Object>> blocks = new ArrayList<>();
        if (a != null && s.fullDays() > 0) {
            blocks.add(m("type", "stats", "items", List.of(
                    m("label", "В среднем", "value", n(a.kcal()), "unit", "ккал", "note",
                            "цель " + n(a.target().kcal())),
                    m("label", "Белки", "value", n(a.protein()), "unit", "г", "note",
                            "цель " + n(a.target().protein())),
                    m("label", "Попал в калории", "value", s.hit().kcal() + " из " + s.fullDays(), "unit", "дн."),
                    m("label", "Серия", "value", String.valueOf(s.streak().current()), "unit", "дн.", "note",
                            "лучшая " + s.streak().best()))));
        }
        blocks.add(m("type", "bars", "title", "Калории по дням", "unit", "ккал", "items", bars));
        if (s.top() != null && !s.top().kcal().isEmpty()) {
            blocks.add(m("type", "table", "title", "Откуда калории", "columns", List.of(
                    m("label", "Продукт"), m("label", "ккал", "align", "end"), m("label", "Доля", "align", "end")),
                    "rows", s.top().kcal().stream().limit(5).map(x -> List.of(x.name(), n(x.amount()),
                            Math.round(x.share() * 100) + " %")).toList()));
        }
        if (!s.weightHidden() && s.weights() != null && s.weights().size() >= 2) {
            blocks.add(m("type", "line", "title", "Вес", "unit", "кг", "points", s.weights().stream()
                    .map(w -> m("label", w.date().getDayOfMonth() + "." + w.date().getMonthValue(), "value",
                            w.kg())).toList(), "target", s.targetWeightKg()));
        }
        if (s.loggedDays() == 0) {
            blocks.add(m("type", "text", "text", "За эти дни записей нет."));
        }
        return new Result(data, view(p.name() + " · " + days + " " + plural(days, "день", "дня", "дней"),
                range(s.from(), s.to()), c.base() + "/progress", blocks));
    }

    private Result search(Call c) {
        String q = requiredString(c.args(), "query");
        int limit = intArg(c.args(), "limit", 10, 1, 30);
        List<Food> found = foods.search(q, limit, c.user().familyId());
        var data = found.stream().map(f -> m("food_id", f.id(), "name", f.name(), "brand", f.brand(),
                "kcal", r0(f.kcal()), "protein", r1(f.protein()), "fat", r1(f.fat()), "carbs", r1(f.carbs()),
                "per", "100 g")).toList();
        return new Result(m("foods", data), null);
    }

    private Result frequent(Call c) {
        Profile p = profile(c);
        String meal = c.args().get("meal") == null ? null : meal(p, string(c.args(), "meal")).key();
        var list = quick.frequent(c.user(), p.id(), meal, 15);
        return new Result(m("profile", p.name(), "meal", meal, "foods", list.stream().map(f -> m("food_id",
                f.foodId(), "name", f.name(), "usual_grams", r0(f.grams()), "kcal", r0(f.kcal()), "times",
                f.count(), "last_on", f.lastOn())).toList()), null);
    }

    // ------------------------------------------------------------------------------------------------ write tools

    private Result logFood(Call c) {
        Profile p = profile(c);
        LocalDate d = date(c.args());
        MealSlot slot = c.args().get("meal") == null ? guessMeal(p) : meal(p, string(c.args(), "meal"));
        Object rawItems = c.args().get("items");
        if (!(rawItems instanceof List<?> list) || list.isEmpty()) {
            throw new ToolError("items: give at least one item");
        }
        if (list.size() > 50) {
            throw new ToolError("items: at most 50");
        }
        List<DiaryController.ItemInput> items = new ArrayList<>();
        int n = 0;
        for (Object o : list) {
            n++;
            if (!(o instanceof Map<?, ?> raw)) {
                throw new ToolError("items[" + n + "]: expected an object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> it = (Map<String, Object>) raw;
            double grams = number(it, "grams", "items[" + n + "].grams");
            if (grams <= 0 || grams > 5000) {
                throw new ToolError("items[" + n + "].grams: expected 1…5000");
            }
            String id = string(it, "food_id");
            String name = string(it, "name");
            if (id != null) {
                UUID foodId = uuid(id, "items[" + n + "].food_id");
                items.add(new DiaryController.ItemInput(foodId, null, grams));
            } else if (name != null && it.get("kcal") != null) {
                String label = "items[" + n + "]";
                items.add(new DiaryController.ItemInput(null, new DiaryController.Estimate(cut(name, 200),
                        range(number(it, "kcal", label + ".kcal"), 0, 950, label + ".kcal"),
                        range(optional(it, "protein", 0), 0, 100, label + ".protein"),
                        range(optional(it, "fat", 0), 0, 100, label + ".fat"),
                        range(optional(it, "carbs", 0), 0, 100, label + ".carbs"),
                        nullable(it, "sugar", label), nullable(it, "fiber", label), nullable(it, "salt", label)),
                        grams));
            } else if (name != null) {
                final int at = n;
                Food f = foods.bestMatch(name, 0.55, c.user().familyId()).orElseThrow(() -> new ToolError("items[" + at + "] «" + name + "»: not in the database. Give kcal, protein, fat, carbs per 100 g "
                        + "(your estimate) or a food_id from search_foods."));
                items.add(new DiaryController.ItemInput(f.id(), null, grams));
            } else {
                throw new ToolError("items[" + n + "]: give food_id, or name (with kcal… per 100 g)");
            }
        }
        java.time.Instant at = eatenAt(c.args(), d, slot);
        var before = diary.day(c.user(), p.id(), d).entries().stream().map(DiaryRepository.Entry::id).toList();
        diary.add(c.user(), p.id(), new DiaryController.EntryInput(d, at, slot.key(), EntrySource.TEXT,
                cut(string(c.args(), "note"), 500), null, null, items));
        var after = diary.day(c.user(), p.id(), d);
        var added = after.entries().stream().filter(e -> !before.contains(e.id())).findFirst().orElseThrow();
        double kcal = added.items().stream().mapToDouble(i -> i.amounts().kcal()).sum();
        Result day = dayResult(c, p, d, "Записано в «" + AssistantController.mealName(slot) + "» · " + n(kcal)
                + " ккал");
        @SuppressWarnings("unchecked")
        var data = new LinkedHashMap<String, Object>((Map<String, Object>) day.data());
        data.put("logged", m("entry_id", added.id(), "meal", AssistantController.mealName(slot), "kcal", r0(kcal),
                "items", added.items().stream().map(i -> m("item_id", i.id(), "name", i.name(), "grams",
                        r1(i.grams()), "kcal", r0(i.amounts().kcal()))).toList()));
        // the card: what was logged, then the day against its targets
        var blocks = new ArrayList<>(blocks(day.view()));
        blocks.removeIf(b -> "list".equals(b.get("type")) || "text".equals(b.get("type")));
        blocks.add(0, m("type", "list", "sections", List.of(m("items", added.items().stream().map(i -> m(
                "title", i.name(), "subtitle", n(i.grams()) + " г", "trailing", n(i.amounts().kcal()) + " ккал",
                "ref", m("entry_id", added.id(), "item_id", i.id()))).toList()))));
        blocks.add(m("type", "actions", "items", List.of(
                m("label", "Весь день", "prompt", "Покажи дневник " + p.name() + " за " + relative(d)),
                m("label", "Отменить", "prompt", "Удали только что записанное"))));
        Map<String, Object> view = new LinkedHashMap<>(day.view());
        view.put("blocks", blocks);
        return new Result(data, view);
    }

    private Result setGrams(Call c) {
        UUID entry = uuid(requiredString(c.args(), "entry_id"), "entry_id");
        UUID item = uuid(requiredString(c.args(), "item_id"), "item_id");
        double grams = range(number(c.args(), "grams", "grams"), 0.1, 5000, "grams");
        diary.changeGrams(c.user(), entry, item, new DiaryController.GramsInput(grams));
        return afterChange(c, entry, "Порция изменена");
    }

    private Result move(Call c) {
        UUID entry = uuid(requiredString(c.args(), "entry_id"), "entry_id");
        Profile p = profileOfEntry(c, entry);
        MealSlot s = meal(p, requiredString(c.args(), "meal"));
        diary.move(c.user(), entry, new DiaryController.MealInput(s.key()));
        return afterChange(c, entry, "Перенесено в «" + AssistantController.mealName(s) + "»");
    }

    private Result deleteItem(Call c) {
        UUID entry = uuid(requiredString(c.args(), "entry_id"), "entry_id");
        UUID item = uuid(requiredString(c.args(), "item_id"), "item_id");
        Profile p = profileOfEntry(c, entry);
        LocalDate d = dayOfEntry(entry);
        diary.deleteItem(c.user(), entry, item);
        return dayResult(c, p, d, "Удалено");
    }

    private Result deleteEntry(Call c) {
        UUID entry = uuid(requiredString(c.args(), "entry_id"), "entry_id");
        Profile p = profileOfEntry(c, entry);
        LocalDate d = dayOfEntry(entry);
        diary.delete(c.user(), entry);
        return dayResult(c, p, d, "Запись удалена");
    }

    private Result water(Call c) {
        Profile p = profile(c);
        LocalDate d = date(c.args());
        int ml = intArg(c.args(), "ml", 0, 50, 2000);
        var w = statsApi.addWater(c.user(), p.id(), new StatsController.WaterInput(d, ml));
        return new Result(m("profile", p.name(), "date", d, "added_ml", ml, "water_ml", w.ml(), "target_ml",
                w.targetMl()), view("Вода · +" + ml + " мл", p.name() + " · " + relative(d), c.base() + "/?day=" + d,
                List.of(m("type", "progress", "items", List.of(bar("Вода", w.ml(), w.targetMl(), "мл", "water"))))));
    }

    private Result weight(Call c) {
        Profile p = profile(c);
        LocalDate d = date(c.args());
        double kg = range(number(c.args(), "kg", "kg"), 20, 300, "kg");
        var list = statsApi.addWeight(c.user(), p.id(), new StatsController.WeightInput(d, kg));
        var recent = list.stream().skip(Math.max(0, list.size() - 30)).toList();
        List<Map<String, Object>> blocks = new ArrayList<>();
        blocks.add(m("type", "stats", "items", List.of(m("label", "Вес", "value", n1(kg), "unit", "кг"))));
        if (recent.size() >= 2) {
            blocks.add(m("type", "line", "unit", "кг", "points", recent.stream().map(w -> m("label",
                    w.date().getDayOfMonth() + "." + w.date().getMonthValue(), "value", w.kg())).toList()));
        }
        return new Result(m("profile", p.name(), "date", d, "kg", kg, "recent", recent),
                view("Вес записан", p.name() + " · " + relative(d), c.base() + "/progress", blocks));
    }

    private Result afterChange(Call c, UUID entry, String heading) {
        return dayResult(c, profileOfEntry(c, entry), dayOfEntry(entry), heading);
    }

    // ------------------------------------------------------------------------------------------------ resolving

    private ZoneId zone() {
        return stats.zone();
    }

    /** Whether the person chose that their assistant sees the whole family (Settings → «Ассистенты»); else only their own diary. */
    private boolean family(AuthUser user) {
        return jdbc.sql("SELECT mcp_family FROM users WHERE id = ?").param(user.id()).query(Boolean.class).optional()
                .orElse(false);
    }

    /** The profiles the assistant may see and touch at all: the family's, or only the caller's own. */
    private List<Profile> visible(AuthUser user) {
        List<Profile> all = profiles.findAll(user.familyId());
        return family(user) ? all : all.stream().filter(p -> user.id().equals(p.userId())).toList();
    }

    private static boolean editable(AuthUser user, Profile p) {
        return user.isAdmin() || user.id().equals(p.userId());
    }

    private Profile profile(Call c) {
        String given = string(c.args(), "profile");
        List<Profile> all = visible(c.user());
        if (all.isEmpty()) {
            throw new ToolError("no diary is linked to your account; ask a parent to link one in the app");
        }
        boolean family = family(c.user());
        String names = String.join(", ", all.stream().map(Profile::name).toList());
        if (given == null) {
            return all.stream().filter(p -> c.user().id().equals(p.userId())).findFirst()
                    .or(() -> all.size() == 1 ? Optional.of(all.get(0)) : Optional.empty())
                    .orElseThrow(() -> new ToolError("profile: say whose diary — one of: " + names));
        }
        try {
            UUID id = UUID.fromString(given);
            return all.stream().filter(p -> p.id().equals(id)).findFirst()
                    .orElseThrow(() -> new ToolError("profile: no such id; people: " + names + (family ? ""
                            : " (this assistant sees only the caller's own diary; the family is switched on in the app, Settings → Ассистенты)")));
        } catch (IllegalArgumentException notId) {
            String g = fold(given);
            var exact = all.stream().filter(p -> fold(p.name()).equals(g)).toList();
            if (exact.size() == 1) {
                return exact.get(0);
            }
            var partial = all.stream().filter(p -> fold(p.name()).startsWith(g) || g.startsWith(fold(p.name())))
                    .toList();
            if (partial.size() == 1) {
                return partial.get(0);
            }
            throw new ToolError("profile: «" + given + "» is " + (partial.isEmpty() ? "nobody" : "ambiguous")
                    + "; people: " + names + (family ? " (or pass profile_id from get_overview)"
                    : " — this assistant sees only the caller's own diary; the whole family is switched on in the app, Settings → Ассистенты"));
        }
    }

    private Profile profileOfEntry(Call c, UUID entry) {
        UUID id = entries.profileOfEntry(entry).orElseThrow(() -> new ToolError("entry_id: no such entry"));
        return visible(c.user()).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new ToolError("entry_id: no such entry"));
    }

    private LocalDate dayOfEntry(UUID entry) {
        return jdbc.sql("SELECT eaten_on FROM meal_entries WHERE id = ?").param(entry).query(LocalDate.class)
                .optional().orElseThrow(() -> new ToolError("entry_id: no such entry"));
    }

    private MealSlot meal(Profile p, String given) {
        var all = slots.all(p.id());
        if (all.containsKey(given)) {
            return all.get(given);
        }
        String g = fold(given);
        var active = slots.active(p.id());
        return active.stream().filter(s -> fold(AssistantController.mealName(s)).equals(g)
                        || fold(s.key()).equals(g)).findFirst()
                .or(() -> active.stream().filter(s -> fold(AssistantController.mealName(s)).startsWith(g))
                        .findFirst())
                .orElseThrow(() -> new ToolError("meal: «" + given + "» — " + p.name() + " has: " + String.join(", ",
                        active.stream().map(s -> AssistantController.mealName(s) + " (" + s.key() + ")").toList())));
    }

    /** The meal whose start is the latest one not after now; one without a start time never wins. */
    private MealSlot guessMeal(Profile p) {
        LocalTime now = LocalTime.now(zone());
        var active = slots.active(p.id());
        MealSlot best = null;
        for (MealSlot s : active) {
            if (s.startsAt() != null && !s.startsAt().isAfter(now)
                    && (best == null || s.startsAt().isAfter(best.startsAt()))) {
                best = s;
            }
        }
        if (best == null) {
            best = active.stream().filter(s -> s.startsAt() != null)
                    .max(java.util.Comparator.comparing(MealSlot::startsAt)).orElse(active.get(0));
        }
        return best;
    }

    private java.time.Instant eatenAt(Map<String, Object> args, LocalDate d, MealSlot slot) {
        String t = string(args, "time");
        LocalTime time;
        if (t != null) {
            try {
                time = LocalTime.parse(t.length() == 4 ? "0" + t : t, HM);
            } catch (DateTimeParseException e) {
                throw new ToolError("time: expected 'HH:MM'");
            }
        } else if (d.equals(stats.today())) {
            return java.time.Instant.now();
        } else {
            time = slot.startsAt() == null ? LocalTime.of(12, 0) : slot.startsAt().plusMinutes(60);
        }
        return d.atTime(time).atZone(zone()).toInstant();
    }

    private LocalDate date(Map<String, Object> args) {
        String s = string(args, "date");
        LocalDate today = stats.today();
        if (s == null || s.equalsIgnoreCase("today") || s.equalsIgnoreCase("сегодня")) {
            return today;
        }
        if (s.equalsIgnoreCase("yesterday") || s.equalsIgnoreCase("вчера")) {
            return today.minusDays(1);
        }
        try {
            LocalDate d = LocalDate.parse(s);
            if (d.isAfter(today)) {
                throw new ToolError("date: " + s + " is in the future (today is " + today + ")");
            }
            return d;
        } catch (DateTimeParseException e) {
            throw new ToolError("date: expected 'YYYY-MM-DD', 'today' or 'yesterday'");
        }
    }

    // ------------------------------------------------------------------------------------------------ arguments

    static String string(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) {
            return null;
        }
        if (!(v instanceof String s)) {
            if (v instanceof Number) {
                return v.toString();
            }
            throw new ToolError(key + ": expected a string");
        }
        return s.isBlank() ? null : s.strip();
    }

    private static String requiredString(Map<String, Object> args, String key) {
        String s = string(args, key);
        if (s == null) {
            throw new ToolError(key + ": required");
        }
        return s;
    }

    private static double number(Map<String, Object> args, String key, String label) {
        Object v = args.get(key);
        if (v instanceof Number num) {
            return num.doubleValue();
        }
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s.strip().replace(',', '.'));
            } catch (NumberFormatException e) {
                // falls through
            }
        }
        throw new ToolError(label + ": expected a number");
    }

    private static double optional(Map<String, Object> args, String key, double fallback) {
        return args.get(key) == null ? fallback : number(args, key, key);
    }

    private static Double nullable(Map<String, Object> args, String key, String label) {
        return args.get(key) == null ? null : range(number(args, key, label + "." + key), 0, 100, label + "." + key);
    }

    private static double range(double v, double lo, double hi, String label) {
        if (Double.isNaN(v) || v < lo || v > hi) {
            throw new ToolError(label + ": expected " + lo + "…" + hi);
        }
        return v;
    }

    private static int intArg(Map<String, Object> args, String key, int fallback, int lo, int hi) {
        if (args.get(key) == null) {
            if (fallback < lo) {
                throw new ToolError(key + ": required");
            }
            return fallback;
        }
        return (int) Math.round(range(number(args, key, key), lo, hi, key));
    }

    private static UUID uuid(String s, String label) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            throw new ToolError(label + ": not an id");
        }
    }

    private static String cut(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }

    static String fold(String s) {
        return s.strip().toLowerCase(RU).replace('ё', 'е');
    }

    // ------------------------------------------------------------------------------------------------ JSON shapes

    /** A map in the order given, nulls dropped (the card and the model need no empty fields). */
    static Map<String, Object> m(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] != null) {
                out.put((String) kv[i], kv[i + 1]);
            }
        }
        return out;
    }

    private static Map<String, Object> props(Object... kv) {
        return m(kv);
    }

    private static Map<String, Object> str(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> num(String description) {
        return Map.of("type", "number", "minimum", 0, "description", description);
    }

    private static Map<String, Object> schema(Map<String, Object> properties, String... required) {
        return m("type", "object", "properties", properties, "required", List.of(required),
                "additionalProperties", false);
    }

    /** The card (docs/pslink-tz.md, «Отчёты»): version, title, subtitle, a link into the app, blocks. */
    static Map<String, Object> view(String title, String subtitle, String link, List<Map<String, Object>> blocks) {
        return m("v", 1, "app", "nyam", "title", title, "subtitle", subtitle, "link", link, "blocks", blocks);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> blocks(Map<String, Object> view) {
        return (List<Map<String, Object>>) view.get("blocks");
    }

    private static Map<String, Object> bar(String label, double value, double target, String unit, String color) {
        return m("label", label, "value", r0(value), "target", r0(target), "unit", unit, "color", color,
                "text", n(value) + " / " + n(target) + " " + unit);
    }

    private String time(DiaryRepository.Entry e) {
        return e.eatenAt().atZone(zone()).toLocalTime().format(HM);
    }

    private String relative(LocalDate d) {
        LocalDate today = stats.today();
        if (d.equals(today)) {
            return "сегодня";
        }
        if (d.equals(today.minusDays(1))) {
            return "вчера";
        }
        return d.getDayOfMonth() + " " + d.getMonth().getDisplayName(TextStyle.FULL, RU);
    }

    private static String dayTitle(LocalDate d) {
        return d.getDayOfWeek().getDisplayName(TextStyle.FULL, RU) + ", " + d.getDayOfMonth() + " "
                + d.getMonth().getDisplayName(TextStyle.FULL, RU);
    }

    private static String range(LocalDate from, LocalDate to) {
        return from.getDayOfMonth() + " " + from.getMonth().getDisplayName(TextStyle.FULL, RU) + " — "
                + to.getDayOfMonth() + " " + to.getMonth().getDisplayName(TextStyle.FULL, RU);
    }

    static String plural(int n, String one, String few, String many) {
        int a = Math.abs(n) % 100;
        int b = a % 10;
        return a >= 11 && a <= 14 ? many : b == 1 ? one : b >= 2 && b <= 4 ? few : many;
    }

    /** A whole number with a thin space between thousands: «1 450». */
    static String n(double v) {
        long r = Math.round(v);
        String s = Long.toString(Math.abs(r));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) {
                out.append(' ');
            }
            out.append(s.charAt(i));
        }
        return (r < 0 ? "−" : "") + out;
    }

    private static String n1(double v) {
        return String.format(RU, "%.1f", v);
    }

    private static String liters(int ml) {
        return String.format(RU, "%.1f л", ml / 1000.0);
    }

    private static long r0(double v) {
        return Math.round(v);
    }

    private static double r1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
