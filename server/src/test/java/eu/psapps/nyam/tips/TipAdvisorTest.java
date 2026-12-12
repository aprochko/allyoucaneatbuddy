package eu.psapps.nyam.tips;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class TipAdvisorTest {

    private static final TipAdvisor.Item EGG = new TipAdvisor.Item("BREAKFAST", "08:10", "Яйцо", 60, 86, 7.6, 0);

    @Test
    void theBasisChangesWithTheFoodAndEveryThreeHours() {
        String nine = TipAdvisor.basis(List.of(EGG), LocalTime.of(9, 7));
        assertThat(TipAdvisor.basis(List.of(EGG), LocalTime.of(11, 7))).isEqualTo(nine);
        assertThat(TipAdvisor.basis(List.of(EGG), LocalTime.of(12, 7))).isNotEqualTo(nine);
        var more = new TipAdvisor.Item("SNACK", "10:30", "Яблоко", 150, 78, 0.4, 3.6);
        assertThat(TipAdvisor.basis(List.of(EGG, more), LocalTime.of(10, 7))).isNotEqualTo(nine);
    }
}
