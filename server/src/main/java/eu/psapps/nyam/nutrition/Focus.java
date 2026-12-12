package eu.psapps.nyam.nutrition;

/**
 * "What else matters to you" in the goal questionnaire. Some change the numbers (protein, fiber, sugar, salt), the rest
 * only steer the advice.
 */
public enum Focus {
    /** More protein: at least 1.4 g/kg for adults, 1.2 for teens. */
    MORE_PROTEIN,
    /** Fiber target +5 g. */
    MORE_FIBER,
    /** Free sugar at most 5 % of kcal instead of 10 %. */
    LESS_SUGAR,
    /** Salt at most 5 g instead of 6. */
    LESS_SALT,
    /**
     * Breastfeeding (DGE/EFSA): +500 kcal and +23 g protein a day, more drinks, the lactation references for iodine,
     * folate and others, a slow pace when losing, caffeine at most 200 mg. Also shows caffeine on the day.
     */
    BREASTFEEDING,
    /** Show caffeine on the day against its limit. */
    CAFFEINE,
    MORE_VEGETABLES,
    SPORT,
    ROUTINE
}
