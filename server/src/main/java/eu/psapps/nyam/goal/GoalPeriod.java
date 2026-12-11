package eu.psapps.nyam.goal;

import eu.psapps.nyam.nutrition.Focus;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Pace;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * One answer to the goal questionnaire: in force from {@code startedOn} until the next answer starts. Kept forever, so
 * any past day is counted with the goal it had and the statistics can compare periods.
 */
public record GoalPeriod(UUID id, UUID profileId, LocalDate startedOn, Goal goal, Pace pace, Double targetWeightKg,
        Set<Focus> focus, String note) {}
