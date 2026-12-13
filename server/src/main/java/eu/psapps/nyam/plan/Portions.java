package eu.psapps.nyam.plan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The planner's arithmetic, pure (ported from prototypes/prototype-epic-plan.mjs, where it was checked first): the share
 * of the day's energy per meal, a person's portion of a shared dish, what is left for "cook now", a planned day against
 * the corridor, the shopping list.
 */
public final class Portions {

    private Portions() {}

    public static final Map<String, Double> DEFAULT_SHARE =
            Map.of("BREAKFAST", 0.25, "LUNCH", 0.35, "DINNER", 0.30, "SNACK", 0.10);
    static final int MIN_G = 80;
    static final int MAX_G = 700;

    /** Shares of the day per meal key, in the person's order; own meals split what the standard ones leave. */
    public static Map<String, Double> shares(List<String> keys) {
        Map<String, Double> s = new LinkedHashMap<>();
        double sum = 0;
        int own = 0;
        for (String k : keys) {
            Double d = DEFAULT_SHARE.get(k);
            if (d != null) {
                s.put(k, d);
                sum += d;
            } else {
                own++;
            }
        }
        double rest = own == 0 ? 0 : Math.max(0.1 * own, 1 - sum) / own;
        for (String k : keys) {
            s.putIfAbsent(k, rest);
        }
        double total = s.values().stream().mapToDouble(Double::doubleValue).sum();
        s.replaceAll((k, v) -> total > 0 ? v / total : 0);
        return s;
    }

    /** A meal the person does not have: its standard share, else a quarter. */
    public static double share(List<String> keys, String meal) {
        Double d = shares(keys).get(meal);
        return d != null ? d : DEFAULT_SHARE.getOrDefault(meal, 0.25);
    }

    /** Grams of a dish giving {@code kcal}, rounded to 10 g within 80…700 g; null when too little is left to eat it. */
    public static Integer gramsFor(double kcal100, double kcal) {
        if (kcal100 <= 0) {
            return MIN_G;
        }
        double g = kcal / kcal100 * 100;
        if (g < MIN_G * 0.6) {
            return null;
        }
        return (int) Math.min(MAX_G, Math.max(MIN_G, Math.round(g / 10.0) * 10));
    }

    /** For a planned meal: the person's target times the meal's share. */
    public static Integer planned(double kcal100, double targetKcal, List<String> keys, String meal) {
        return gramsFor(kcal100, targetKcal * share(keys, meal));
    }

    /** For "cook now": what is left of today, keeping the later meals' shares in reserve. */
    public static double leftForNow(double targetKcal, double eatenKcal, List<String> keys, String meal) {
        var s = shares(keys);
        int at = keys.indexOf(meal);
        double later = 0;
        if (at >= 0) {
            for (String k : keys.subList(at + 1, keys.size())) {
                later += s.get(k);
            }
        }
        return Math.max(0, targetKcal - eatenKcal - targetKcal * later);
    }

    public enum Status { LOW, OK, HIGH }

    /** Planned energy against what those meals should bring (±10 %, as on «Сегодня»). */
    public static Status check(double plannedKcal, double expectedKcal) {
        if (expectedKcal <= 0) {
            return Status.OK;
        }
        double r = plannedKcal / expectedKcal;
        return r < 0.9 ? Status.LOW : r > 1.1 ? Status.HIGH : Status.OK;
    }

    /** «Куриное филе (охл.)» and «куриное  филе» are one line. */
    public static String key(String name) {
        return name.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\(.*?\\)", "").replaceAll("\\s+", " ")
                .strip();
    }

    /** {@code fridgeId}: the fridge item it is taken from, if any. */
    public record Ingredient(String name, double grams, java.util.UUID fridgeId) {

        public Ingredient(String name, double grams) {
            this(name, grams, null);
        }
    }

    /** A planned dish for the list: its pot and how much of it the eaters get. */
    public record Cooked(List<Ingredient> ingredients, double yieldGrams, double eatenGrams) {}

    /** At home: grams when known, null for "there is some" (the whole line goes). */
    public record Home(String name, Double grams) {}

    public record Line(String name, int grams) {}

    /** Ingredients scaled to the portions, summed by name, minus what is at home, rounded up to 50 g. */
    public static List<Line> shopping(List<Cooked> planned, List<Home> home) {
        Map<String, double[]> need = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (Cooked c : planned) {
            double pot = c.yieldGrams() > 0 ? c.yieldGrams()
                    : c.ingredients().stream().mapToDouble(Ingredient::grams).sum();
            if (pot <= 0) {
                continue;
            }
            double f = c.eatenGrams() / pot;
            for (Ingredient i : c.ingredients()) {
                String k = key(i.name());
                names.putIfAbsent(k, i.name().strip());
                need.computeIfAbsent(k, x -> new double[1])[0] += i.grams() * f;
            }
        }
        for (Home h : home) {
            String k = key(h.name());
            double[] n = need.get(k);
            if (n == null) {
                continue;
            }
            if (h.grams() == null) {
                need.remove(k);
            } else {
                n[0] -= h.grams();
                if (n[0] <= 0) {
                    need.remove(k);
                }
            }
        }
        List<Line> out = new ArrayList<>();
        need.forEach((k, g) -> {
            if (g[0] > 0) {
                out.add(new Line(names.get(k), (int) (Math.ceil(g[0] / 50) * 50)));
            }
        });
        return out;
    }
}
