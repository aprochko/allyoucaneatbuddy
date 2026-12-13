package eu.psapps.nyam.fridge;

import static org.assertj.core.api.Assertions.assertThat;

import eu.psapps.nyam.fridge.Fridge.Change;
import eu.psapps.nyam.fridge.Fridge.Item;
import eu.psapps.nyam.fridge.Fridge.Kind;
import eu.psapps.nyam.fridge.Fridge.Seen;
import eu.psapps.nyam.fridge.Fridge.Unit;
import eu.psapps.nyam.fridge.Fridge.Use;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The cases of prototypes/prototype-epic-fridge.mjs on the real module. */
class FridgeTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
    final UUID f1 = UUID.randomUUID(), f2 = UUID.randomUUID(), f3 = UUID.randomUUID(), f4 = UUID.randomUUID(),
            f5 = UUID.randomUUID();

    List<Item> fridge() {
        return List.of(
                new Item(f1, "Куриное филе", 600.0, Unit.g, null, LocalDate.of(2026, 12, 14), true),
                new Item(f2, "Яйца", 6.0, Unit.pcs, 60.0, LocalDate.of(2026, 12, 25), true),
                new Item(f3, "Молоко", 1000.0, Unit.ml, null, LocalDate.of(2026, 12, 16), false),
                new Item(f4, "Кабачок", 2.0, Unit.pcs, 300.0, LocalDate.of(2026, 12, 18), true),
                new Item(f5, "Горчица", null, Unit.g, null, null, false));
    }

    @Test
    void photoOfOneShelfAddsUpdatesAndOnlyOffersRemoval() {
        var ch = Fridge.diff(fridge(), List.of(
                new Seen(f2, "яйца", 4.0, Unit.pcs, 60.0, null),
                new Seen(null, "Творог 5%", 400.0, Unit.g, null, 5),
                new Seen(f3, "молоко", 1000.0, Unit.ml, null, null)), TODAY);
        var real = ch.stream().filter(c -> c.kind() != Kind.GONE).toList();
        assertThat(real).extracting(Change::kind, Change::name, Change::qty)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(Kind.UPDATE, "Яйца", 4.0),
                        org.assertj.core.groups.Tuple.tuple(Kind.ADD, "Творог 5%", 400.0));
        assertThat(real.get(1).expires()).isEqualTo(LocalDate.of(2026, 12, 18));
        var gone = ch.stream().filter(c -> c.kind() == Kind.GONE).toList();
        assertThat(gone).extracting(Change::name).containsExactly("Куриное филе", "Кабачок", "Горчица");
        assertThat(gone).noneMatch(Change::tick);
    }

    @Test
    void sameAmountWithinTenPercentIsNoChangeAndNameMatchesWithoutRef() {
        var ch = Fridge.diff(fridge(), List.of(new Seen(null, "КУРИНОЕ ФИЛЕ", 580.0, Unit.g, null, null)), TODAY);
        assertThat(ch).allMatch(c -> c.kind() == Kind.GONE);
    }

    @Test
    void moreThanBeforeKeepsTheEarlierDate() {
        var ch = Fridge.diff(fridge(), List.of(new Seen(f1, "курица", 1600.0, Unit.g, null, 3)), TODAY);
        var u = ch.stream().filter(c -> c.kind() == Kind.UPDATE).findFirst().orElseThrow();
        assertThat(u.qty()).isEqualTo(1600.0);
        assertThat(u.expires()).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    @Test
    void oneStoredItemNamedTwiceAddsTheSecond() {
        var ch = Fridge.diff(fridge(), List.of(new Seen(f4, "кабачок", 1.0, Unit.pcs, 300.0, null),
                new Seen(f4, "баклажан", 1.0, Unit.pcs, 250.0, null)), TODAY);
        assertThat(ch.stream().filter(c -> c.kind() != Kind.GONE).map(Change::kind)).containsExactly(Kind.UPDATE,
                Kind.ADD);
    }

    @Test
    void cookingTakesGramsAndHalfPiecesAndReportsWhatRanOut() {
        var r = Fridge.cook(fridge(), List.of(new Use(f1, "куриное филе", 600), new Use(f2, "яйца", 130),
                new Use(f4, "кабачок", 300), new Use(null, "Молоко", 200), new Use(null, "соль", 5)));
        assertThat(r.gone()).containsExactly("Куриное филе");
        assertThat(qty(r.left(), f2)).isEqualTo(3.5);
        assertThat(qty(r.left(), f4)).isEqualTo(1.0);
        assertThat(qty(r.left(), f3)).isEqualTo(800.0);
    }

    @Test
    void cookingMoreThanThereIsEmptiesAndUnknownAmountStays() {
        var r = Fridge.cook(fridge(), List.of(new Use(f3, "молоко", 1500), new Use(f5, "горчица", 10)));
        assertThat(r.gone()).containsExactly("Молоко");
        assertThat(r.left()).extracting(Item::id).contains(f5);
    }

    @Test
    void soonIsSpoiledAndWithinTwoDaysSoonestFirst() {
        var f = new java.util.ArrayList<>(fridge());
        f.add(new Item(UUID.randomUUID(), "Сметана", 200.0, Unit.g, null, LocalDate.of(2026, 12, 12), false));
        assertThat(Fridge.soon(f, TODAY)).extracting(Fridge.Soon::name, Fridge.Soon::daysLeft).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Сметана", -1L),
                org.assertj.core.groups.Tuple.tuple("Куриное филе", 1L));
    }

    @Test
    void refsAndLinesForTheModel() {
        var f = fridge();
        assertThat(Fridge.ref(f, "f2")).isEqualTo(f2);
        assertThat(Fridge.ref(f, " F5 ")).isEqualTo(f5);
        assertThat(Fridge.ref(f, "f9")).isNull();
        assertThat(Fridge.ref(f, "")).isNull();
        assertThat(Fridge.ref(f, "яйца")).isNull();
        String lines = Fridge.lines(f, TODAY);
        assertThat(lines).contains("f1. Куриное филе — 600 г, до завтра").contains("f2. Яйца — 6 шт., ещё 12 дн.")
                .contains("f5. Горчица\n");
        assertThat(Fridge.gramsOf(f.get(1))).isEqualTo(360.0);
        assertThat(Fridge.gramsOf(f.get(4))).isNull();
    }

    @Test
    void versionIgnoresAmountsButNotWhatIsThere() {
        var f = fridge();
        var cooked = Fridge.cook(f, List.of(new Use(f3, "молоко", 200))).left();
        assertThat(Fridge.version(cooked)).isEqualTo(Fridge.version(f));
        assertThat(Fridge.version(f.subList(0, 4))).isNotEqualTo(Fridge.version(f));
    }

    static double qty(List<Item> items, UUID id) {
        return items.stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow().qty();
    }
}
