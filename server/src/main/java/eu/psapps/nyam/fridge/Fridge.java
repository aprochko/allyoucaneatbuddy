package eu.psapps.nyam.fridge;

import eu.psapps.nyam.plan.Portions;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The fridge's arithmetic (validated in prototypes/prototype-epic-fridge.mjs): what a photo changes in the stored
 * list, what a cooked dish takes off it, what spoils soon. A photo shows a shelf, not the whole fridge, so stored
 * items it does not show are only offered for removal, unticked.
 */
public final class Fridge {

    private Fridge() {}

    public static final int SOON_DAYS = 2;
    private static final double EPS = 0.05;

    public enum Unit { g, ml, pcs }

    public enum Kind { ADD, UPDATE, GONE }

    public record Item(UUID id, String name, Double qty, Unit unit, Double gramsPerUnit, LocalDate expires,
            boolean approx) {}

    /** What the AI saw: {@code fridgeId} when it recognised a stored item. qty null: amount unknown. */
    public record Seen(UUID fridgeId, String name, Double qty, Unit unit, Double gramsPerUnit, Integer expiresInDays) {}

    public record Change(Kind kind, UUID id, String name, Double from, Double qty, Unit unit, Double gramsPerUnit,
            LocalDate expires, boolean approx, boolean tick) {}

    /** An ingredient of a cooked dish: {@code fridgeId} when the planner took it from the fridge. */
    public record Use(UUID fridgeId, String name, double grams) {}

    public record Cooked(List<Item> left, List<String> gone) {}

    public record Soon(UUID id, String name, long daysLeft) {}

    public static Double gramsOf(Item i) {
        if (i.qty() == null) {
            return null;
        }
        return i.unit() == Unit.pcs ? i.qty() * (i.gramsPerUnit() == null ? 100 : i.gramsPerUnit()) : i.qty();
    }

    public static List<Change> diff(List<Item> fridge, List<Seen> seen, LocalDate today) {
        Map<UUID, Item> byId = new LinkedHashMap<>();
        Map<String, Item> byKey = new LinkedHashMap<>();
        for (Item i : fridge) {
            byId.put(i.id(), i);
            byKey.putIfAbsent(Portions.key(i.name()), i);
        }
        Set<UUID> matched = new HashSet<>();
        List<Change> out = new ArrayList<>();
        for (Seen s : seen) {
            Item old = s.fridgeId() != null && byId.containsKey(s.fridgeId()) ? byId.get(s.fridgeId())
                    : byKey.get(Portions.key(s.name()));
            LocalDate expires = s.expiresInDays() == null ? null : today.plusDays(s.expiresInDays());
            if (old == null || matched.contains(old.id())) {
                out.add(new Change(Kind.ADD, null, s.name(), null, s.qty(), s.unit(), s.gramsPerUnit(), expires,
                        expires != null, true));
                continue;
            }
            matched.add(old.id());
            boolean sameQty = same(old.qty(), s.qty());
            if (sameQty && old.unit() == s.unit()) {
                continue;
            }
            boolean more = old.qty() != null && s.qty() != null && s.qty() > old.qty();
            LocalDate keep = more && old.expires() == null ? expires : old.expires();
            boolean approx = more && old.expires() == null ? expires != null : old.approx();
            out.add(new Change(Kind.UPDATE, old.id(), old.name(), old.qty(), s.qty(), s.unit(),
                    s.gramsPerUnit() != null ? s.gramsPerUnit() : old.gramsPerUnit(), keep, approx, true));
        }
        for (Item i : fridge) {
            if (!matched.contains(i.id())) {
                out.add(new Change(Kind.GONE, i.id(), i.name(), i.qty(), null, i.unit(), null, null, false, false));
            }
        }
        return out;
    }

    private static boolean same(Double a, Double b) {
        if (a == null || b == null) {
            return a == b;
        }
        return Math.abs(a - b) <= Math.max(EPS, 0.1 * a);
    }

    /** A dish was cooked: its fridge ingredients come off, pieces in halves; unknown amounts stay. */
    public static Cooked cook(List<Item> fridge, List<Use> uses) {
        List<Item> left = new ArrayList<>(fridge);
        List<String> gone = new ArrayList<>();
        for (Use u : uses) {
            Item item = null;
            for (Item i : left) {
                if (u.fridgeId() != null && i.id().equals(u.fridgeId())) {
                    item = i;
                    break;
                }
            }
            if (item == null) {
                String k = Portions.key(u.name());
                item = left.stream().filter(i -> Portions.key(i.name()).equals(k)).findFirst().orElse(null);
            }
            if (item == null || item.qty() == null) {
                continue;
            }
            double take = item.unit() == Unit.pcs
                    ? Math.ceil(u.grams() / (item.gramsPerUnit() == null ? 100 : item.gramsPerUnit()) * 2 - EPS) / 2
                    : u.grams();
            double qty = Math.round((item.qty() - take) * 10) / 10.0;
            int at = left.indexOf(item);
            if (qty <= EPS) {
                gone.add(item.name());
                left.remove(at);
            } else {
                left.set(at, new Item(item.id(), item.name(), qty, item.unit(), item.gramsPerUnit(), item.expires(),
                        item.approx()));
            }
        }
        return new Cooked(left, gone);
    }

    public static List<Soon> soon(List<Item> fridge, LocalDate today) {
        return fridge.stream().filter(i -> i.expires() != null)
                .map(i -> new Soon(i.id(), i.name(), ChronoUnit.DAYS.between(today, i.expires())))
                .filter(s -> s.daysLeft() <= SOON_DAYS)
                .sorted(Comparator.comparingLong(Soon::daysLeft)).toList();
    }

    /** "Ideas at hand" are made again only when this changes: what is there and its dates, not small amounts. */
    public static String version(List<Item> fridge) {
        var s = new StringBuilder();
        fridge.stream().sorted(Comparator.comparing(Item::id)).forEach(i -> s.append(i.id()).append(i.expires())
                .append(';'));
        return Integer.toHexString(s.toString().hashCode());
    }

    /** The list as the AI sees it: short refs f1, f2… that it gives back to say which stored item it means. */
    public static String lines(List<Item> fridge, LocalDate today) {
        var s = new StringBuilder();
        for (int n = 0; n < fridge.size(); n++) {
            Item i = fridge.get(n);
            s.append("f").append(n + 1).append(". ").append(i.name());
            if (i.qty() != null) {
                s.append(" — ").append(amount(i));
            }
            if (i.expires() != null) {
                long d = ChronoUnit.DAYS.between(today, i.expires());
                s.append(d < 0 ? ", просрочено" : d == 0 ? ", до сегодня" : d == 1 ? ", до завтра"
                        : ", ещё " + d + " дн.");
            }
            s.append('\n');
        }
        return s.toString();
    }

    /** f3 → the third item's id; anything else → null. */
    public static UUID ref(List<Item> fridge, String ref) {
        if (ref == null || !ref.strip().matches("[fF]\\d{1,4}")) {
            return null;
        }
        int n = Integer.parseInt(ref.strip().substring(1)) - 1;
        return n >= 0 && n < fridge.size() ? fridge.get(n).id() : null;
    }

    static String amount(Item i) {
        double q = i.qty();
        String n = q == Math.rint(q) ? String.valueOf((long) q) : String.valueOf(q);
        return n + switch (i.unit()) {
            case g -> " г";
            case ml -> " мл";
            case pcs -> " шт.";
        };
    }
}
