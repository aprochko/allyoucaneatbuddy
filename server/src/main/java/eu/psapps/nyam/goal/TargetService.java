package eu.psapps.nyam.goal;

import eu.psapps.nyam.nutrition.DailyTargets;
import eu.psapps.nyam.nutrition.Person;
import eu.psapps.nyam.nutrition.TargetCalculator;
import eu.psapps.nyam.profile.Profile;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/** A day's targets for a profile: its body data and the goal answer that was in force that day. */
@Service
public class TargetService {

    private final GoalRepository goals;

    public TargetService(GoalRepository goals) {
        this.goals = goals;
    }

    public DailyTargets on(Profile p, LocalDate day) {
        return TargetCalculator.compute(person(p, day, p.weightKg()));
    }

    Person person(Profile p, LocalDate day, double weightKg) {
        return person(p, day, weightKg, goals.activeOn(p.id(), day).orElse(null));
    }

    /**
     * The goal period in force on each day, from one read: the newest that started by then, else the first one.
     * For statistics over many days.
     */
    public java.util.function.Function<LocalDate, GoalPeriod> periods(java.util.UUID profileId) {
        var all = goals.findAll(profileId);
        return day -> all.stream().filter(g -> !g.startedOn().isAfter(day)).findFirst()
                .orElse(all.isEmpty() ? null : all.get(all.size() - 1));
    }

    public DailyTargets on(Profile p, LocalDate day, GoalPeriod period) {
        return TargetCalculator.compute(person(p, day, p.weightKg(), period));
    }

    static Person person(Profile p, LocalDate day, double weightKg, GoalPeriod period) {
        return period == null
                ? new Person(p.sex(), p.ageOn(day), weightKg, p.heightCm(), p.basePal(), p.goal())
                : new Person(p.sex(), p.ageOn(day), weightKg, p.heightCm(), p.basePal(), period.goal(),
                        period.pace(), period.focus());
    }
}
