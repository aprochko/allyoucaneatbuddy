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
        var period = goals.activeOn(p.id(), day).orElse(null);
        return period == null
                ? new Person(p.sex(), p.ageOn(day), weightKg, p.heightCm(), p.basePal(), p.goal())
                : new Person(p.sex(), p.ageOn(day), weightKg, p.heightCm(), p.basePal(), period.goal(),
                        period.pace(), period.focus());
    }
}
