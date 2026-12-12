package eu.psapps.nyam.stats;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.diary.MealSlot;
import eu.psapps.nyam.diary.MealSlotRepository;
import eu.psapps.nyam.goal.GoalPeriod;
import eu.psapps.nyam.goal.TargetService;
import eu.psapps.nyam.nutrition.DailyTargets;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.stats.StatsCalculator.DayTarget;
import eu.psapps.nyam.stats.StatsView.Target;
import eu.psapps.nyam.tips.TipEngine;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Service;

@Service
public class StatsService {

    private final StatsRepository repo;
    private final TargetService targets;
    private final MealSlotRepository slots;
    private final NyamProperties props;

    public StatsService(StatsRepository repo, TargetService targets, MealSlotRepository slots, NyamProperties props) {
        this.repo = repo;
        this.targets = targets;
        this.slots = slots;
        this.props = props;
    }

    public java.time.ZoneId zone() {
        return props.zone();
    }

    public LocalDate today() {
        return LocalDate.now(props.zone());
    }

    /** Whether {@code user} looks at a child's profile that is not their own: weight is then for the parent only. */
    public static boolean parentView(AuthUser user, Profile p, LocalDate day) {
        return p.ageOn(day) < 18 && !user.id().equals(p.userId());
    }

    /** A minor looking at their own profile does not see weight (docs/research.md 10.5). */
    static boolean weightHidden(AuthUser user, Profile p, LocalDate day) {
        return p.ageOn(day) < 18 && user.id().equals(p.userId());
    }

    public StatsView stats(AuthUser user, Profile p, LocalDate from, LocalDate to) {
        long len = to.toEpochDay() - from.toEpochDay() + 1;
        LocalDate prevFrom = from.minusDays(len);
        var rows = repo.days(p.id(), prevFrom, to, props.zone());
        var days = rows.stream().filter(r -> !r.date().isBefore(from)).toList();
        var prevDays = rows.stream().filter(r -> r.date().isBefore(from)).toList();
        List<MealSlot> active = slots.active(p.id());
        Map<String, String> names = new LinkedHashMap<>();
        slots.all(p.id()).forEach((k, s) -> names.put(k, s.name()));
        Function<LocalDate, GoalPeriod> periods = targets.periods(p.id());
        Map<GoalPeriod, Map<Integer, DayTarget>> cache = new HashMap<>();
        Function<LocalDate, DayTarget> dayTargets = d -> {
            GoalPeriod g = periods.apply(d);
            // Targets change with the period and with age; cache by both.
            return cache.computeIfAbsent(g, k -> new HashMap<>())
                    .computeIfAbsent(p.ageOn(d), a -> target(targets.on(p, d, g), g == null ? p.goal() : g.goal()));
        };
        GoalPeriod current = periods.apply(to);
        var in = new StatsCalculator.Input(from, to, today(), days, prevDays, repo.meals(p.id(), from, to, props.zone()),
                repo.items(p.id(), from, to), repo.water(p.id(), prevFrom, to), repo.weights(p.id(), from, to),
                repo.loggedDates(p.id(), to), dayTargets, names, active.stream().map(MealSlot::key).toList(),
                current == null ? null : current.targetWeightKg(), weightHidden(user, p, to));
        return StatsCalculator.compute(in);
    }

    static DayTarget target(DailyTargets t, Goal goal) {
        return new DayTarget(new Target(t.kcal(), t.proteinG(), t.fatG(), t.carbsG(), t.fiberG(), t.freeSugarMaxG(),
                t.saltMaxG(), t.waterMl()), goal);
    }

    /** Advice for {@code day}: its own numbers plus the seven days before it. */
    public List<TipEngine.Tip> tips(AuthUser user, Profile p, LocalDate day) {
        StatsView week = stats(user, p, day.minusDays(7), day.minusDays(1));
        StatsView today = stats(user, p, day, day);
        LocalDate now = today();
        GoalPeriod g = targets.periods(p.id()).apply(day);
        boolean parent = parentView(user, p, day);
        var weights = parent || p.ageOn(day) < 18 ? List.<StatsView.Weight>of()
                : repo.weights(p.id(), day.minusDays(21), day);
        List<MealSlot> active = slots.active(p.id());
        boolean lateSlot = active.stream().anyMatch(s -> !s.key().matches("BREAKFAST|LUNCH|DINNER|SNACK")
                && s.startsAt() != null && !s.startsAt().isBefore(LocalTime.of(21, 0)));
        var ctx = new TipEngine.Context(week, today.days().get(0),
                day.equals(now) ? ZonedDateTime.now(props.zone()).toLocalTime() : null,
                today.streak().current(), today.streak().today(), p.ageOn(day), parent,
                p.teenView() == Profile.TeenView.HABITS && !parent, p.name(), g == null ? p.goal() : g.goal(),
                g == null ? Set.of() : g.focus(), g == null ? null : g.targetWeightKg(), weights,
                active.stream().anyMatch(s -> s.key().equals("BREAKFAST")), lateSlot,
                day.equals(now) ? repo.tipFoods(p.id(), day.minusDays(60)) : List.of());
        var tips = TipEngine.tips(ctx);
        if (p.ageOn(day) < 18) {
            tips = tips.stream().filter(t -> !TipEngine.ADULT_ONLY.contains(t.key())).toList();
        }
        return tips;
    }
}
