package eu.psapps.nyam.tips;

import eu.psapps.nyam.nutrition.Focus;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.stats.StatsView;
import eu.psapps.nyam.stats.StatsView.Day;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rule-based advice (docs/roadmap.md 3.3). A pure function of the statistics: the server sends a key and numbers,
 * the client words it. Never about weight or "too many calories" for someone under 18; never blaming; week tips need
 * at least four full days.
 */
public final class TipEngine {

    public enum Scope { DAY, WEEK }

    public enum Tone { POSITIVE, NUDGE, CARE }

    /** {@code variant}: which wording: self (adult), teen, parent (about a child), habits (a teen without numbers). */
    public record Tip(String key, Scope scope, Tone tone, int priority, String variant, Map<String, Object> params) {}

    /**
     * {@code week}: the seven days before {@code day}, with the week before as {@code prev}; {@code today}: the day
     * itself; {@code now}: the local time when {@code day} is today, else null (a past day is over).
     */
    public record Context(StatsView week, Day today, LocalTime now, int streak, boolean streakToday, int age,
            boolean parent, boolean habits, String name, Goal goal, Set<Focus> focus, Double targetWeightKg,
            List<StatsView.Weight> weights21, boolean hasBreakfast, boolean lateSlot, List<Candidate> foods) {}

    /** A food the family eats, to suggest: its usual portion and values per 100 g. */
    public record Candidate(java.util.UUID foodId, String name, double grams, double kcal100, double protein100,
            double fiber100) {}

    private static final Set<Integer> MILESTONES = Set.of(3, 7, 14, 30, 60, 100, 150, 200, 365);
    private static final Pattern NATURAL_SUGAR = Pattern.compile(
            "(?iu).*(яблок|банан|груш|апельсин|мандарин|виноград|ягод|клубник|малин|черник|молок|кефир|фрукт|изюм"
                    + "|финик|арбуз|дын|персик|киви|черешн|вишн|слив|абрикос|манго|ананас|хурм|гранат|йогурт натур).*");

    private TipEngine() {}

    public static List<Tip> tips(Context c) {
        List<Tip> out = new ArrayList<>();
        boolean minor = c.age() < 18;
        String variant = c.parent() ? "parent" : minor ? (c.habits() ? "habits" : "teen") : "self";
        StatsView w = c.week();

        // Day tips.
        if (c.streakToday() && MILESTONES.contains(c.streak())) {
            out.add(tip("streak", Scope.DAY, Tone.POSITIVE, 30, variant, Map.of("n", c.streak())));
        }
        Day d = c.today();
        LocalTime now = c.now();
        boolean dayOver = now == null || !now.isBefore(LocalTime.of(17, 0));
        // During the day a gap counts against what is usually eaten by now: nothing before 8:00, all by 20:00.
        double expected = now == null ? 1 : Math.clamp((now.toSecondOfDay() / 60.0 - 8 * 60) / (12 * 60.0), 0, 1);
        boolean judge = d != null && (now == null ? d.full() : d.logged() && !now.isBefore(LocalTime.of(13, 0)));
        if (judge && d.target().protein() > 0) {
            double left = d.target().protein() - d.protein();
            double share = now == null ? 0.6 : expected * 0.7;
            if (d.protein() < d.target().protein() * share && left >= 20) {
                var food = pick(c.foods(), Candidate::protein100, 8, left, 8);
                if (food != null) {
                    out.add(tip("protein_food", Scope.DAY, Tone.NUDGE, 60, variant, suggestion(left, food,
                            food.protein100())));
                } else {
                    out.add(tip("protein_left", Scope.DAY, Tone.NUDGE, 60, variant, Map.of("left", Math.round(left))));
                }
            }
        }
        if (judge && (dayOver || now != null) && d.target().fiber() > 0) {
            double left = d.target().fiber() - d.fiber();
            double share = now == null ? 0.5 : expected * 0.6;
            if (d.fiber() < d.target().fiber() * share && left >= 8) {
                var food = pick(c.foods(), Candidate::fiber100, 2.5, left, 3);
                if (food != null) {
                    out.add(tip("fiber_food", Scope.DAY, Tone.NUDGE, 45, variant, suggestion(left, food,
                            food.fiber100())));
                } else {
                    out.add(tip("fiber_left", Scope.DAY, Tone.NUDGE, 45, variant, Map.of("left", Math.round(left))));
                }
            }
        }
        if (d != null && now != null && !d.logged() && !now.isBefore(LocalTime.of(9, 0))) {
            out.add(tip("start_day", Scope.DAY, Tone.NUDGE, 15, variant, Map.of()));
        }

        // Week tips.
        int full = w.fullDays();
        if (w.loggedDays() >= 4 && full < 3) {
            out.add(tip("log_more", Scope.WEEK, Tone.NUDGE, 20, variant, Map.of()));
        }
        if (full >= 4) {
            week(c, w, variant, minor, out);
        }
        out.sort(Comparator.comparingInt(Tip::priority).reversed());
        return out;
    }

    private static void week(Context c, StatsView w, String variant, boolean minor, List<Tip> out) {
        var avg = w.avg();
        var t = avg.target();
        List<Day> full = w.days().stream().filter(Day::full).toList();
        int n = full.size();

        // Fiber.
        int fiberDays = w.hit().fiber();
        if (fiberDays >= Math.min(5, n)) {
            out.add(tip("fiber_good", Scope.WEEK, Tone.POSITIVE, 35, variant, Map.of("k", fiberDays, "n", n)));
        } else if (t.fiber() > 0 && avg.fiber() < t.fiber() * 0.7) {
            out.add(tip("fiber_low", Scope.WEEK, Tone.NUDGE, 50, variant,
                    Map.of("avg", Math.round(avg.fiber()), "target", Math.round(t.fiber()))));
        }

        // Protein.
        if (t.protein() > 0 && w.hit().protein() >= Math.min(5, n)) {
            out.add(tip("protein_good", Scope.WEEK, Tone.POSITIVE, 34, variant,
                    Map.of("k", w.hit().protein(), "n", n)));
        }
        if (c.hasBreakfast()) {
            var b = w.meals().stream().filter(m -> m.key().equals("BREAKFAST")).findFirst().orElse(null);
            double limit = minor ? 12 : 15;
            if (b != null && b.days() >= 4 && b.avgProtein() < limit && b.avgProtein() < t.protein() * 0.2) {
                out.add(tip("protein_breakfast", Scope.WEEK, Tone.NUDGE, 45, variant,
                        Map.of("avg", Math.round(b.avgProtein()))));
            }
            // Breakfast skipped: full days without a breakfast entry.
            if (b != null) {
                int skipped = n - b.days();
                boolean intermittent = !minor && !c.focus().contains(Focus.ROUTINE);
                if (skipped >= 4 && !intermittent) {
                    out.add(tip("breakfast_skipped", Scope.WEEK, Tone.NUDGE, 40, variant, Map.of("k", skipped)));
                }
            }
        }

        // Sugar: total sugar against a free-sugar limit, so 1.5x; fruit and milk as the main source do not count.
        int sugarDays = (int) full.stream().filter(x -> x.sugar() > x.target().sugarMax() * 1.5).count();
        var sugarTop = w.top().sugar();
        boolean natural = !sugarTop.isEmpty() && NATURAL_SUGAR.matcher(sugarTop.get(0).name()).matches();
        if (sugarDays >= 3 && !natural) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("k", sugarDays);
            p.put("n", n);
            p.put("top1", sugarTop.isEmpty() ? "" : sugarTop.get(0).name());
            p.put("top2", sugarTop.size() < 2 ? "" : sugarTop.get(1).name());
            out.add(tip("sugar_over", Scope.WEEK, Tone.NUDGE, 55, variant, p));
        }
        if (w.prev() != null && w.prevFullDays() >= 4 && w.prev().sugar() > 0
                && avg.sugar() <= w.prev().sugar() * 0.8) {
            out.add(tip("sugar_better", Scope.WEEK, Tone.POSITIVE, 36, variant,
                    Map.of("pct", Math.round((1 - avg.sugar() / w.prev().sugar()) * 100))));
        }

        // Salt.
        if (t.saltMax() > 0 && avg.salt() > t.saltMax() * 1.2) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("avg", Math.round(avg.salt() * 10) / 10.0);
            p.put("max", Math.round(t.saltMax() * 10) / 10.0);
            out.add(tip("salt_over", Scope.WEEK, Tone.NUDGE, 30, variant, p));
        }

        // Late dinner.
        if (!c.lateSlot()) {
            int late = (int) full.stream().filter(x -> x.lastAt() != null && x.lastAt().compareTo("21:30") >= 0
                    && x.kcalAfter21() >= x.kcal() * 0.25).count();
            if (late >= 3) {
                out.add(tip("late_dinner", Scope.WEEK, Tone.NUDGE, 35, variant, Map.of("k", late)));
            }
        }

        // Energy.
        double low = minor ? 0.85 : 0.8;
        if (t.kcal() > 0 && avg.kcal() < t.kcal() * low) {
            int k = (int) full.stream().filter(x -> x.kcal() < x.target().kcal() * low).count();
            out.add(tip("kcal_low", Scope.WEEK, Tone.CARE, 70, variant,
                    Map.of("avg", Math.round(avg.kcal()), "target", t.kcal(), "k", k, "name", c.name())));
        } else if (!minor && c.goal() == Goal.LOSE && t.kcal() > 0 && avg.kcal() > t.kcal() * 1.1) {
            var slot = w.meals().stream().max(Comparator.comparingDouble(StatsView.MealStat::share)).orElse(null);
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("avg", Math.round(avg.kcal()));
            p.put("target", t.kcal());
            p.put("slot", slot == null ? "" : slot.key());
            p.put("slotName", slot == null || slot.name() == null ? "" : slot.name());
            out.add(tip("kcal_over", Scope.WEEK, Tone.NUDGE, 40, variant, p));
        } else if (w.hit().kcal() >= Math.min(5, n)) {
            out.add(tip("kcal_good", Scope.WEEK, Tone.POSITIVE, 33, variant, Map.of("k", w.hit().kcal(), "n", n)));
        }

        // Weight, adults about themselves only, and only a trend towards the goal.
        if (!minor && !c.parent() && (c.goal() == Goal.LOSE || c.goal() == Goal.GAIN) && c.weights21().size() >= 3) {
            double delta = c.weights21().get(c.weights21().size() - 1).kg() - c.weights21().get(0).kg();
            boolean towards = c.goal() == Goal.LOSE ? delta <= -0.3 : delta >= 0.3;
            if (towards) {
                out.add(tip("weight_trend", Scope.WEEK, Tone.POSITIVE, 25, variant,
                        Map.of("delta", Math.round(delta * 10) / 10.0)));
            }
        }

        // Water.
        if (t.waterMl() > 0 && avg.waterMl() > 0 && avg.waterMl() < t.waterMl() * 0.6) {
            out.add(tip("water_low", Scope.WEEK, Tone.NUDGE, 28, variant,
                    Map.of("avg", avg.waterMl(), "target", t.waterMl())));
        }
    }

    /**
     * The food whose usual portion gives the most of a nutrient towards {@code left} (at least {@code minGain}),
     * among those with at least {@code min100} per 100 g.
     */
    static Candidate pick(List<Candidate> foods, java.util.function.ToDoubleFunction<Candidate> per100, double min100,
            double left, double minGain) {
        Candidate best = null;
        double bestScore = 0;
        for (Candidate f : foods == null ? List.<Candidate>of() : foods) {
            double v = per100.applyAsDouble(f);
            if (v < min100 || f.grams() <= 0) {
                continue;
            }
            double gain = v * f.grams() / 100;
            double score = Math.min(gain, left);
            if (gain >= minGain && score > bestScore) {
                best = f;
                bestScore = score;
            }
        }
        return best;
    }

    private static Map<String, Object> suggestion(double left, Candidate f, double per100) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("left", Math.round(left));
        p.put("food", f.name());
        p.put("foodId", f.foodId().toString());
        p.put("grams", Math.round(f.grams()));
        p.put("gain", Math.round(per100 * f.grams() / 100));
        return p;
    }

    private static Tip tip(String key, Scope scope, Tone tone, int priority, String variant,
            Map<String, Object> params) {
        Map<String, Object> p = params;
        if (variant.equals("habits")) {
            p = new LinkedHashMap<>();
            for (var e : params.entrySet()) {
                if (!(e.getValue() instanceof Number) || e.getKey().equals("k") || e.getKey().equals("n")) {
                    p.put(e.getKey(), e.getValue());
                }
            }
        }
        return new Tip(key, scope, tone, priority, variant, p);
    }

    /** Keys a minor must never get, whoever looks. */
    public static final Set<String> ADULT_ONLY = Set.of("kcal_over", "weight_trend");
}
