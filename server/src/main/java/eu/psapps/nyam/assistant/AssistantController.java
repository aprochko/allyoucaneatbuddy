package eu.psapps.nyam.assistant;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.diary.DiaryController;
import eu.psapps.nyam.diary.DiaryRepository;
import eu.psapps.nyam.diary.MealSlot;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileAccess;
import eu.psapps.nyam.review.ReviewController;
import eu.psapps.nyam.review.WeekReviewer;
import eu.psapps.nyam.stats.StatsService;
import eu.psapps.nyam.stats.StatsView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The diary assistant: questions about a day and the week, and corrections. The model refers to items by their number
 * in the list it was shown; this controller turns those into proposals with real ids, which the app applies through
 * the diary's own endpoints once the person taps them.
 */
@RestController
public class AssistantController {

    public record Message(boolean fromPerson, @NotBlank @Size(max = 2000) String text) {}

    public record AskInput(@NotNull LocalDate day, @NotNull @Size(min = 1, max = 30) List<@Valid Message> messages) {}

    /** {@code label}: what the item is, as the diary shows it. */
    public record Proposal(Answer.Kind kind, UUID entryId, UUID itemId, String label, double fromGrams, double grams,
            String meal, String fromMeal, eu.psapps.nyam.goal.GoalController.GoalInput goal) {

        Proposal(Answer.Kind kind, UUID entryId, UUID itemId, String label, double fromGrams, double grams,
                String meal, String fromMeal) {
            this(kind, entryId, itemId, label, fromGrams, grams, meal, fromMeal, null);
        }
    }

    public record Reply(String reply, List<Proposal> proposals) {}

    /** An item of the day as numbered for the model. */
    record Ref(DiaryRepository.Entry entry, DiaryRepository.Item item) {}

    private final ProfileAccess access;
    private final DiaryController diary;
    private final StatsService stats;
    private final Assistant assistant;

    private final eu.psapps.nyam.ai.AiUsage usage;
    private final eu.psapps.nyam.goal.GoalRepository goals;
    private final eu.psapps.nyam.plan.PlanRepository plans;
    private final eu.psapps.nyam.fridge.FridgeService fridge;

    public AssistantController(ProfileAccess access, DiaryController diary, StatsService stats, Assistant assistant,
            eu.psapps.nyam.ai.AiUsage usage, eu.psapps.nyam.goal.GoalRepository goals,
            eu.psapps.nyam.plan.PlanRepository plans, eu.psapps.nyam.fridge.FridgeService fridge) {
        this.plans = plans;
        this.fridge = fridge;
        this.usage = usage;
        this.goals = goals;
        this.access = access;
        this.diary = diary;
        this.stats = stats;
        this.assistant = assistant;
    }

    @PostMapping("/api/profiles/{id}/assistant")
    public Reply ask(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody AskInput in) {
        Profile p = access.read(user, id);
        if (!in.messages().getLast().fromPerson()) {
            throw ApiException.bad("assistant_last_turn");
        }
        boolean canEdit = user.isAdmin() || user.id().equals(p.userId());
        var day = diary.day(user, id, in.day());
        var refs = refs(day.entries());
        var week = stats.stats(user, p, in.day().minusDays(6), in.day());
        var audience = ReviewController.audience(user, p, in.day());
        var period = goals.activeOn(id, in.day()).orElse(null);
        var prefs = plans.prefs(id);
        String context = context(p, in.day(), day, refs, week, audience, canEdit, stats.zone(), period)
                + (prefs.dislikes().isBlank() ? "" : "Не ест / аллергия: " + prefs.dislikes() + ". Соблюдай строго.\n")
                + (prefs.likes().isBlank() ? "" : "Любит: " + prefs.likes() + ".\n")
                + fridgeText(user, in.day());
        var turns = in.messages().stream().map(m -> new Assistant.Turn(m.fromPerson(), m.text())).toList();
        Answer a = usage.as(user.id(), "assistant", () -> assistant.answer(context, turns));
        if (a.offTopic()) {
            usage.offTopic(user.id(), "assistant");
            return new Reply(a.reply(), List.of());
        }
        if (!canEdit) {
            return new Reply(a.reply(), List.of());
        }
        var out = proposals(a.changes(), refs, day.meals());
        if (audience != WeekReviewer.Audience.TEEN) {
            goal(a.goals(), p, period).ifPresent(out::add);
        }
        return new Reply(a.reply(), out);
    }

    /** The model's goal setting when it is sane and differs from the current one. Pure. */
    static java.util.Optional<Proposal> goal(List<Answer.GoalChange> changes, Profile p,
            eu.psapps.nyam.goal.GoalPeriod current) {
        if (changes == null || changes.isEmpty() || changes.getFirst() == null || changes.getFirst().goal() == null) {
            return java.util.Optional.empty();
        }
        var g = changes.getFirst();
        var focus = new java.util.TreeSet<eu.psapps.nyam.nutrition.Focus>();
        if (g.focus() != null) {
            g.focus().stream().filter(java.util.Objects::nonNull).forEach(focus::add);
        }
        if (p.sex() != eu.psapps.nyam.nutrition.Sex.FEMALE) {
            focus.remove(eu.psapps.nyam.nutrition.Focus.BREASTFEEDING);
        }
        var pace = g.goal() == eu.psapps.nyam.nutrition.Goal.MAINTAIN || g.pace() == null
                ? eu.psapps.nyam.nutrition.Pace.NORMAL : g.pace();
        Double weight = g.goal() != eu.psapps.nyam.nutrition.Goal.MAINTAIN && g.targetWeightKg() >= 20
                && g.targetWeightKg() <= 300 ? Math.round(g.targetWeightKg() * 10) / 10.0 : null;
        var in = new eu.psapps.nyam.goal.GoalController.GoalInput(g.goal(), pace, weight, java.util.Set.copyOf(focus),
                current == null ? null : current.note());
        if (current != null && current.goal() == in.goal() && current.pace() == in.pace()
                && java.util.Objects.equals(current.targetWeightKg(), in.targetWeightKg())
                && current.focus().equals(in.focus())) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Proposal(Answer.Kind.SET_GOAL, null, null, p.name(), 0, 0, null, null, in));
    }

    static List<Ref> refs(List<DiaryRepository.Entry> entries) {
        var out = new ArrayList<Ref>();
        for (var e : entries) {
            for (var i : e.items()) {
                out.add(new Ref(e, i));
            }
        }
        return out;
    }

    /** The model's changes that make sense: a known item, a sane weight, a known meal; each item once. */
    static List<Proposal> proposals(List<Answer.Change> changes, List<Ref> refs, List<MealSlot> meals) {
        var out = new ArrayList<Proposal>();
        if (changes == null) {
            return out;
        }
        for (var c : changes) {
            if (c == null || c.kind() == null || c.item() < 1 || c.item() > refs.size()) {
                continue;
            }
            Ref r = refs.get(c.item() - 1);
            String label = r.item().name();
            String from = r.entry().meal();
            Proposal p = switch (c.kind()) {
                case SET_GRAMS -> c.grams() > 0 && c.grams() <= 5000 && Math.abs(c.grams() - r.item().grams()) >= 0.5
                        ? new Proposal(c.kind(), r.entry().id(), r.item().id(), label, r.item().grams(),
                                Math.round(c.grams() * 10) / 10.0, null, from)
                        : null;
                case DELETE_ITEM -> new Proposal(c.kind(), r.entry().id(), r.item().id(), label, r.item().grams(), 0,
                        null, from);
                case MOVE_ENTRY -> c.meal() != null && !c.meal().equals(from)
                        && meals.stream().anyMatch(m -> m.key().equals(c.meal()))
                        ? new Proposal(c.kind(), r.entry().id(), null, label, r.item().grams(), 0, c.meal(), from)
                        : null;
                case SET_GOAL -> null;
            };
            boolean dup = p != null && out.stream().anyMatch(o -> java.util.Objects.equals(o.entryId(), p.entryId())
                    && java.util.Objects.equals(o.itemId(), p.itemId()) && o.kind() == p.kind());
            if (p != null && !dup) {
                out.add(p);
            }
        }
        return out;
    }

    public static String mealName(MealSlot m) {
        if (m.name() != null && !m.name().isBlank()) {
            return m.name();
        }
        return switch (m.key()) {
            case "BREAKFAST" -> "Завтрак";
            case "LUNCH" -> "Обед";
            case "DINNER" -> "Ужин";
            case "SNACK" -> "Перекус";
            default -> m.key();
        };
    }

    /** What the model knows: who, which day, the numbered items, totals against targets, the week. Pure. */
    static String context(Profile p, LocalDate day, DiaryController.DayView d, List<Ref> refs, StatsView week,
            WeekReviewer.Audience audience, boolean canEdit, ZoneId zone, eu.psapps.nyam.goal.GoalPeriod period) {
        var s = new StringBuilder();
        int age = p.ageOn(day);
        s.append(switch (audience) {
            case SELF -> "Собеседник — " + p.name() + ", " + age + " лет, пишет о себе. Обращайся на «ты».\n";
            case TEEN -> "Собеседник — подросток " + p.name() + ", " + age + " лет. Обращайся на «ты». Не говори о "
                    + "весе, фигуре и похудении — только об энергии для учёбы, спорта и роста.\n";
            case PARENT -> "Собеседник — родитель; дневник ребёнка по имени " + p.name() + " (" + age + " лет). "
                    + "Обращайся на «ты». Не обсуждай вес и фигуру ребёнка.\n";
        });
        if (!canEdit) {
            s.append("Этот дневник собеседнику только для чтения: не предлагай изменений.\n");
        }
        s.append("День: ").append(day).append(" (").append(day.getDayOfWeek().getDisplayName(
                java.time.format.TextStyle.FULL, Locale.forLanguageTag("ru"))).append(").\n");
        s.append("Приёмы пищи (ключ = название): ");
        s.append(String.join(", ", d.meals().stream().map(m -> m.key() + " = " + mealName(m)).toList()))
                .append(".\n");
        if (refs.isEmpty()) {
            s.append("В этот день пока ничего не записано.\n");
        } else {
            s.append("Записи дня:\n");
            var time = DateTimeFormatter.ofPattern("HH:mm");
            for (int i = 0; i < refs.size(); i++) {
                var r = refs.get(i);
                var a = r.item().amounts();
                String meal = d.meals().stream().filter(m -> m.key().equals(r.entry().meal())).findFirst()
                        .map(AssistantController::mealName).orElse(r.entry().meal());
                Double caf = a.nutrients().get(eu.psapps.nyam.nutrition.Nutrients.CAFFEINE);
                s.append(String.format(Locale.ROOT, "#%d [%s, %s] %s — %.0f г: %.0f ккал, Б %.1f, Ж %.1f, У %.1f, "
                                + "клетчатка %.1f, сахар %.1f%s%n", i + 1, meal,
                        r.entry().eatenAt().atZone(zone).toLocalTime().format(time), r.item().name(),
                        r.item().grams(), a.kcal(), a.protein(), a.fat(), a.carbs(), a.fiber(), a.sugar(),
                        caf == null ? "" : String.format(Locale.ROOT, ", кофеин %.0f мг", caf)));
            }
        }
        var t = d.targets();
        var tot = d.totals();
        s.append(String.format(Locale.ROOT, "Итого за день / цель: энергия %.0f / %d ккал (коридор ±10%%), белок "
                        + "%.0f / %.0f г, жиры %.0f / %.0f г, углеводы %.0f / %.0f г, клетчатка %.0f / %.0f г, "
                        + "сахар %.0f г (ориентир до %.0f г), соль %.1f г (до %.1f г).%n", tot.kcal(), t.kcal(),
                tot.protein(), t.proteinG(), tot.fat(), t.fatG(), tot.carbs(), t.carbsG(), tot.fiber(), t.fiberG(),
                tot.sugar(), t.freeSugarMaxG(), tot.salt(), t.saltMaxG()));
        s.append(String.format(Locale.ROOT, "Кофеин за день: %.0f мг (до %.0f мг; считается только у продуктов, где "
                        + "он известен). Вода: цель %d мл.%n",
                tot.nutrients().getOrDefault(eu.psapps.nyam.nutrition.Nutrients.CAFFEINE, 0.0), t.caffeineMaxMg(),
                t.waterMl()));
        if (week.fullDays() > 0) {
            var a = week.avg();
            s.append(String.format(Locale.ROOT, "Неделя %s – %s: полных дней %d из 7; в среднем за полный день "
                            + "%.0f ккал (цель %d), белок %.0f г (цель %.0f), клетчатка %.0f г (цель %.0f), сахар %.0f г.%n",
                    week.from(), week.to(), week.fullDays(), a.kcal(), a.target().kcal(), a.protein(),
                    a.target().protein(), a.fiber(), a.target().fiber(), a.sugar()));
            if (!week.top().kcal().isEmpty()) {
                s.append("Чаще всего за неделю: ").append(String.join(", ",
                        week.top().kcal().stream().limit(8).map(StatsView.Source::name).toList())).append(".\n");
            }
        }
        var goal = period != null ? period.goal() : p.goal();
        if (audience != WeekReviewer.Audience.TEEN && goal != null) {
            s.append("Цель: ").append(switch (goal) {
                case LOSE -> "снизить вес";
                case GAIN -> "набрать вес";
                default -> "поддерживать вес";
            }).append(".\n");
            s.append("Текущая настройка целей: goal=").append(goal);
            if (period != null) {
                s.append(", pace=").append(period.pace()).append(", targetWeightKg=")
                        .append(period.targetWeightKg() == null ? "нет" : period.targetWeightKg())
                        .append(", focus=").append(period.focus().stream().map(Enum::name).sorted().toList());
            }
            s.append(". Вес в профиле ").append(p.weightKg()).append(" кг, пол ").append(p.sex()).append(".\n");
            if (t.notes().contains(eu.psapps.nyam.nutrition.TargetCalculator.NOTE_BREASTFEEDING)) {
                s.append("Цели уже учитывают грудное вскармливание (DGE).\n");
            }
            if (!canEdit) {
                s.append("Цели собеседнику только для чтения.\n");
            }
        } else if (audience == WeekReviewer.Audience.TEEN) {
            s.append("Цели не меняй и не предлагай.\n");
        }
        return s.toString();
    }

    /** What the family has at home: «что приготовить» is answered from it, first what spoils soon. */
    private String fridgeText(AuthUser user, java.time.LocalDate day) {
        String lines = fridge.describe(user.familyId(), day);
        return lines == null ? "" : "Холодильник семьи (что есть дома; на вопросы «что приготовить» предлагай из "
                + "этого, сначала то, что скоро испортится):\n" + lines.replaceAll("(?m)^f\\d+\\. ", "- ");
    }
}
