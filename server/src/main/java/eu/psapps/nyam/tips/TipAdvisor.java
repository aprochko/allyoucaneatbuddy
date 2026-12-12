package eu.psapps.nyam.tips;

import eu.psapps.nyam.ai.FoodRecognizer;
import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.auth.Role;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.diary.MealSlot;
import eu.psapps.nyam.diary.MealSlotRepository;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileRepository;
import eu.psapps.nyam.stats.StatsRepository;
import eu.psapps.nyam.stats.StatsService;
import eu.psapps.nyam.stats.StatsView;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The hourly advice: from 8 to 21 in the family's zone, for everyone who logged food today, Claude looks at the day so
 * far and writes one tip for the next hours, suggesting a food the family eats. Asked again only when the day's food
 * changed or three hours passed, so a quiet day costs a few requests.
 */
@Service
public class TipAdvisor {

    private static final Logger log = LoggerFactory.getLogger(TipAdvisor.class);
    static final int FIRST_HOUR = 8;
    static final int LAST_HOUR = 21;
    /** A tip older than this is not shown: the day has moved on. */
    static final int FRESH_HOURS = 4;
    /** The rule-based day nudges the advice replaces. */
    static final java.util.Set<String> SUPERSEDED = java.util.Set.of("protein_food", "protein_left", "fiber_food",
            "fiber_left", "start_day");

    static final String SYSTEM = """
            You are the friendly nutrition helper in a family food diary. Once an hour you look at what one person \\
            has eaten today so far and write ONE short tip for the next few hours.

            - Russian. Address an adult as «ты». For someone under 18 the reader is a parent: write about the child \\
            by name, in the third person («Маше до нормы белка…»).
            - Concrete and practical: a number and an action. Best: a food from the family's list with grams that \\
            fits the next meal still ahead («Творог 5% 200 г на полдник — ещё 34 г белка»). Use its id.
            - Judge against the time of day: by 13:00 about a third of the day's food is normal, by 18:00 about two \\
            thirds; do not nag about a gap the remaining meals will close anyway.
            - Priorities: enough energy and protein, then fiber and vegetables, then water; for someone with a goal \\
            to lose weight, a lighter option for the evening if the day is already near the target.
            - Never shame or moralise, no diet talk; for under-18 never about weight or "too many calories". No \\
            medical claims.
            - If the day is on track and there is nothing useful to add, either praise briefly and concretely or \\
            set show to false.""";

    private final FoodRecognizer ai;
    private final ProfileRepository profiles;
    private final StatsService stats;
    private final StatsRepository repo;
    private final MealSlotRepository slots;
    private final JdbcClient jdbc;
    private final eu.psapps.nyam.ai.AiUsage usage;

    public TipAdvisor(FoodRecognizer ai, ProfileRepository profiles, StatsService stats, StatsRepository repo,
            MealSlotRepository slots, JdbcClient jdbc, eu.psapps.nyam.ai.AiUsage usage) {
        this.usage = usage;
        this.ai = ai;
        this.profiles = profiles;
        this.stats = stats;
        this.repo = repo;
        this.slots = slots;
        this.jdbc = jdbc;
    }

    /** The stored tip for today, if there is a fresh one to show. */
    public record Stored(String title, String text, String tone, UUID foodId, String foodName, Double grams,
            String meal, OffsetDateTime madeAt) {}

    public Optional<Stored> current(UUID profileId, LocalDate day) {
        return jdbc.sql("""
                        SELECT title, text, tone, food_id, food_name, grams, meal, made_at FROM ai_tips
                        WHERE profile_id = ? AND day = ? AND shown AND made_at > now() - make_interval(hours => ?)""")
                .params(profileId, day, FRESH_HOURS)
                .query((rs, i) -> new Stored(rs.getString("title"), rs.getString("text"), rs.getString("tone"),
                        rs.getObject("food_id", UUID.class), rs.getString("food_name"),
                        rs.getObject("grams") == null ? null : rs.getDouble("grams"), rs.getString("meal"),
                        rs.getObject("made_at", OffsetDateTime.class)))
                .optional();
    }

    /**
     * {@code tips} with the stored advice put in by priority. Today only; not for a minor looking at their own
     * profile (the advice speaks to a parent about the child).
     */
    public List<TipEngine.Tip> with(AuthUser viewer, Profile p, LocalDate day, List<TipEngine.Tip> tips) {
        if (!day.equals(stats.today()) || (p.ageOn(day) < 18 && viewer.id().equals(p.userId()))) {
            return tips;
        }
        var stored = current(p.id(), day);
        if (stored.isEmpty()) {
            return tips;
        }
        var s = stored.get();
        var params = new java.util.LinkedHashMap<String, Object>();
        params.put("title", s.title());
        params.put("text", s.text());
        if (s.foodId() != null) {
            params.put("foodId", s.foodId());
            params.put("food", s.foodName());
            params.put("grams", s.grams());
            if (s.meal() != null) {
                params.put("meal", s.meal());
            }
        }
        var tip = new TipEngine.Tip("ai", TipEngine.Scope.DAY, TipEngine.Tone.valueOf(s.tone()), 65, "self", params);
        var out = new java.util.ArrayList<TipEngine.Tip>(tips.size() + 1);
        boolean put = false;
        for (var t : tips) {
            if (SUPERSEDED.contains(t.key())) {
                continue; // the advice already looks at the same day
            }
            if (!put && t.priority() < tip.priority()) {
                out.add(tip);
                put = true;
            }
            out.add(t);
        }
        if (!put) {
            out.add(tip);
        }
        return out;
    }

    @Scheduled(cron = "0 7 * * * *", zone = "${nyam.zone:Europe/Berlin}")
    public void hourly() {
        if (!ai.enabled()) {
            return;
        }
        int hour = ZonedDateTime.now(stats.zone()).getHour();
        if (hour < FIRST_HOUR || hour > LAST_HOUR) {
            return;
        }
        int asked = 0;
        for (Profile p : profiles.findAll()) {
            try {
                if (advise(p, false)) {
                    asked++;
                }
            } catch (Exception e) {
                log.warn("Advice for a profile failed: {}", e.toString());
            }
        }
        if (asked > 0) {
            log.info("Hourly advice written for {} profile(s)", asked);
        }
    }

    /** One run for one profile; {@code force} asks even when nothing changed. Whether Claude was asked. */
    public boolean advise(Profile p, boolean force) {
        LocalDate day = stats.today();
        LocalTime now = ZonedDateTime.now(stats.zone()).toLocalTime();
        List<Item> items = items(p.id(), day);
        if (items.isEmpty()) {
            return false;
        }
        String basis = basis(items, now);
        String stored = jdbc.sql("SELECT basis FROM ai_tips WHERE profile_id = ? AND day = ?").params(p.id(), day)
                .query(String.class).optional().orElse(null);
        if (!force && basis.equals(stored)) {
            return false;
        }
        // The profile's own view (or a parent's for a child): weight is not part of the question anyway.
        var viewer = new AuthUser(p.userId() == null ? new UUID(0, 0) : p.userId(), "advice", "advice", Role.MEMBER,
                null, profiles.familyOf(p.id()).orElseThrow(), false);
        StatsView.Day today = stats.stats(viewer, p, day, day).days().get(0);
        List<MealSlot> meals = slots.active(p.id());
        var foods = repo.tipFoods(p.id(), day.minusDays(60));
        String q = question(p, day, now, today, items, meals, foods);
        AiTip tip = usage.as(p.userId(), "tips", () -> ai.ask(AiTip.class, SYSTEM, q));
        save(p.id(), day, basis, tip, foods, meals);
        return true;
    }

    record Item(String meal, String time, String name, double grams, double kcal, double protein, double fiber) {}

    private List<Item> items(UUID profileId, LocalDate day) {
        var fmt = DateTimeFormatter.ofPattern("HH:mm");
        return jdbc.sql("""
                        SELECT e.meal, e.eaten_at, i.name, i.grams, i.kcal, i.protein, coalesce(i.fiber, 0) AS fiber
                        FROM meal_entries e JOIN meal_items i ON i.entry_id = e.id
                        WHERE e.profile_id = ? AND e.eaten_on = ? ORDER BY e.eaten_at, i.position""")
                .params(profileId, day)
                .query((rs, i) -> new Item(rs.getString("meal"),
                        rs.getObject("eaten_at", OffsetDateTime.class).atZoneSameInstant(stats.zone()).format(fmt),
                        rs.getString("name"), rs.getDouble("grams"), rs.getDouble("kcal"), rs.getDouble("protein"),
                        rs.getDouble("fiber")))
                .list();
    }

    /** What the tip is written from: the day's food and the part of the day (three-hour steps). */
    static String basis(List<Item> items, LocalTime now) {
        var b = new StringBuilder().append(now.getHour() / 3).append('|');
        items.forEach(i -> b.append(i.meal()).append(i.name()).append(i.grams()).append(';'));
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8));
            return String.format("%064x", new BigInteger(1, h));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String question(Profile p, LocalDate day, LocalTime now, StatsView.Day d, List<Item> items,
            List<MealSlot> meals, List<TipEngine.Candidate> foods) {
        var t = d.target();
        int age = p.ageOn(day);
        var b = new StringBuilder();
        b.append("Человек: ").append(p.name()).append(", ").append(age).append(" лет");
        if (age >= 18 && p.goal() != null) {
            b.append(", цель: ").append(switch (p.goal()) {
                case LOSE -> "похудеть";
                case GAIN -> "набрать";
                default -> "поддерживать вес";
            });
        }
        b.append("\nСейчас: ").append(now.format(DateTimeFormatter.ofPattern("HH:mm"))).append('\n');
        b.append(String.format(Locale.ROOT, """
                Съедено за день: %.0f из %d ккал, белок %.0f из %.0f г, клетчатка %.0f из %.0f г, вода %d из %d мл.
                """, d.kcal(), t.kcal(), d.protein(), t.protein(), d.fiber(), t.fiber(), d.waterMl(), t.waterMl()));
        b.append("\nЧто съедено:\n");
        for (Item i : items) {
            b.append(String.format(Locale.ROOT, "- %s %s: %s, %.0f г (%.0f ккал, белок %.0f г)%n", i.time(),
                    mealName(meals, i.meal()), i.name(), i.grams(), i.kcal(), i.protein()));
        }
        b.append("\nПриёмы пищи дальше сегодня:\n");
        boolean any = false;
        for (MealSlot m : meals) {
            if (m.startsAt() != null && m.startsAt().isAfter(now)) {
                b.append("- ").append(m.key()).append(" «").append(mealName(meals, m.key())).append("» с ")
                        .append(m.startsAt()).append('\n');
                any = true;
            }
        }
        if (!any) {
            b.append("(по расписанию больше нет; перекус всё ещё возможен)\n");
        }
        b.append("\nЧто семья обычно ест (id; название; обычная порция; на 100 г: ккал, белок, клетчатка):\n");
        for (var f : foods.stream().limit(30).toList()) {
            b.append(String.format(Locale.ROOT, "- %s; %s; %.0f г; %.0f ккал, %.1f г, %.1f г%n", f.foodId(),
                    f.name(), f.grams(), f.kcal100(), f.protein100(), f.fiber100()));
        }
        return b.toString();
    }

    private static String mealName(List<MealSlot> meals, String key) {
        return meals.stream().filter(m -> m.key().equals(key)).findFirst()
                .map(m -> m.name() != null && !m.name().isBlank() ? m.name() : switch (key) {
                    case "BREAKFAST" -> "Завтрак";
                    case "LUNCH" -> "Обед";
                    case "DINNER" -> "Ужин";
                    case "SNACK" -> "Перекус";
                    default -> key;
                })
                .orElse(key);
    }

    private void save(UUID profileId, LocalDate day, String basis, AiTip tip, List<TipEngine.Candidate> foods,
            List<MealSlot> meals) {
        boolean shown = tip != null && tip.show() && tip.title() != null && !tip.title().isBlank()
                && tip.text() != null && !tip.text().isBlank();
        var food = !shown || tip.foodId() == null ? null
                : foods.stream().filter(f -> f.foodId().toString().equals(tip.foodId().strip())).findFirst()
                        .orElse(null);
        String meal = shown && tip.meal() != null && meals.stream().anyMatch(m -> m.key().equals(tip.meal()))
                ? tip.meal() : null;
        Double grams = food == null ? null
                : Math.clamp(tip.grams() > 0 ? Math.round(tip.grams()) : food.grams(), 5, 1500);
        String tone = shown && tip.tone() != null && tip.tone().matches("POSITIVE|NUDGE|CARE") ? tip.tone() : "NUDGE";
        jdbc.sql("""
                        INSERT INTO ai_tips (profile_id, day, basis, shown, title, text, tone, food_id, food_name, grams,
                                             meal)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (profile_id, day) DO UPDATE SET made_at = now(), basis = excluded.basis,
                            shown = excluded.shown, title = excluded.title, text = excluded.text, tone = excluded.tone,
                            food_id = excluded.food_id, food_name = excluded.food_name, grams = excluded.grams,
                            meal = excluded.meal""")
                .params(profileId, day, basis, shown, shown ? cut(tip.title(), 60) : null,
                        shown ? cut(tip.text(), 220) : null, tone, food == null ? null : food.foodId(),
                        food == null ? null : food.name(), grams, food == null ? null : meal)
                .update();
    }

    private static String cut(String s, int max) {
        String t = s.strip();
        return t.length() <= max ? t : t.substring(0, max - 1).strip() + "…";
    }

    /** For the admin: write the advice now for everyone who ate today (also outside the hours). */
    public int runNow() {
        if (!ai.enabled()) {
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
        int n = 0;
        for (Profile p : profiles.findAll()) {
            if (advise(p, true)) {
                n++;
            }
        }
        return n;
    }
}
