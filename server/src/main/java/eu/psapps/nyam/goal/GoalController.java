package eu.psapps.nyam.goal;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.nutrition.Focus;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Pace;
import eu.psapps.nyam.nutrition.TargetCalculator;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The goal questionnaire and the statistics of each period it opened. */
@RestController
public class GoalController {

    public record GoalInput(@NotNull Goal goal, Pace pace,
            @DecimalMin("20") @DecimalMax("300") Double targetWeightKg, Set<Focus> focus,
            @Size(max = 500) String note) {}

    /**
     * One period with how it went: days with food logged, average intake against the target (the target on the
     * period's first day), and the weight at its start and end.
     */
    public record PeriodView(UUID id, LocalDate startedOn, LocalDate endedOn, boolean current, Goal goal, Pace pace,
            Double targetWeightKg, Set<Focus> focus, String note, int days, int loggedDays, int targetKcal,
            double avgKcal, double targetProtein, double avgProtein, double targetFiber, double avgFiber,
            double maxSugar, double avgSugar, Double weightStart, Double weightEnd) {}

    private final GoalRepository goals;
    private final ProfileAccess access;
    private final TargetService targets;
    private final NyamProperties props;

    public GoalController(GoalRepository goals, ProfileAccess access, TargetService targets, NyamProperties props) {
        this.goals = goals;
        this.access = access;
        this.targets = targets;
        this.props = props;
    }

    @GetMapping("/api/profiles/{id}/goals")
    public List<PeriodView> periods(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Profile p = access.read(user, id);
        LocalDate today = LocalDate.now(props.zone());
        List<PeriodView> out = new ArrayList<>();
        LocalDate nextStart = null;
        for (GoalPeriod g : goals.findAll(id)) {
            LocalDate end = nextStart == null ? today : nextStart.minusDays(1);
            if (end.isBefore(g.startedOn())) {
                end = g.startedOn();
            }
            Double w0 = goals.weightAround(id, g.startedOn()).orElse(null);
            Double w1 = goals.weightAround(id, end).orElse(null);
            var t = TargetCalculator.compute(targets.person(p, g.startedOn(), w0 == null ? p.weightKg() : w0));
            var in = goals.intake(id, g.startedOn(), end);
            int days = (int) (end.toEpochDay() - g.startedOn().toEpochDay()) + 1;
            out.add(new PeriodView(g.id(), g.startedOn(), nextStart == null ? null : end, nextStart == null,
                    g.goal(), g.pace(), g.targetWeightKg(), g.focus(), g.note(), days, in.days(), t.kcal(),
                    r(in.kcal()), t.proteinG(), r(in.protein()), t.fiberG(), r(in.fiber()), t.freeSugarMaxG(),
                    r(in.sugar()), w0, w1));
            nextStart = g.startedOn();
        }
        return out;
    }

    /** A new answer, in force from today until the next one. */
    @PostMapping("/api/profiles/{id}/goals")
    @Transactional
    public List<PeriodView> answer(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody GoalInput in) {
        access.write(user, id);
        save(id, in, user, LocalDate.now(props.zone()));
        return periods(user, id);
    }

    public void save(UUID profileId, GoalInput in, AuthUser user, LocalDate from) {
        String note = in.note() == null || in.note().isBlank() ? null : in.note().strip();
        goals.save(profileId, from, in.goal(), in.pace() == null ? Pace.NORMAL : in.pace(),
                in.goal() == Goal.MAINTAIN ? null : in.targetWeightKg(), in.focus() == null ? Set.of() : in.focus(),
                note, user.id());
    }

    private static double r(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
