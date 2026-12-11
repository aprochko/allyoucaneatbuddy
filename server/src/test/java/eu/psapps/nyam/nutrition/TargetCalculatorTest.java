package eu.psapps.nyam.nutrition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class TargetCalculatorTest {

    @Test
    void adultMaintainUsesMifflin() {
        var p = new Person(Sex.MALE, 40, 80, 180, 1.5, Goal.MAINTAIN);
        // 10*80 + 6.25*180 - 5*40 + 5 = 1730
        assertThat(Energy.bmr(p)).isCloseTo(1730, within(0.01));
        var t = TargetCalculator.compute(p);
        assertThat(t.tee()).isEqualTo(2595);
        assertThat(t.kcal()).isEqualTo(2600);
        assertThat(t.proteinG()).isEqualTo(64.0);
        assertThat(t.fiberG()).isEqualTo(30);
        assertThat(t.bmrFormula()).isEqualTo("mifflin_st_jeor");
        assertThat(t.notes()).isEmpty();
    }

    @Test
    void teenUsesSchofield() {
        var p = new Person(Sex.FEMALE, 14, 40, 160, 1.6, Goal.MAINTAIN);
        // 13.384*40 + 692.6 = 1227.96
        assertThat(Energy.bmr(p)).isCloseTo(1227.96, within(0.01));
        var t = TargetCalculator.compute(p);
        assertThat(t.kcal()).isEqualTo(1960);
        assertThat(t.proteinG()).isEqualTo(36.0);
        assertThat(t.micro().get(Nutrients.CALCIUM)).isEqualTo(1200.0);
        assertThat(t.notes()).contains(TargetCalculator.NOTE_TEEN_REFERENCES);
    }

    @Test
    void adultLoseIsAtMost500Below() {
        var p = new Person(Sex.MALE, 35, 100, 185, 1.6, Goal.LOSE);
        var t = TargetCalculator.compute(p);
        assertThat(t.tee() - t.kcal()).isBetween(490, 510);
        assertThat(t.proteinG()).isEqualTo(120.0);
    }

    @Test
    void teenLoseIsMilder() {
        var p = new Person(Sex.MALE, 15, 80, 175, 1.5, Goal.LOSE);
        var t = TargetCalculator.compute(p);
        // Schofield 17.686*80 + 658.2 = 2073.08; TEE 3109.6; −15 % = −466
        assertThat(t.tee()).isEqualTo(3110);
        assertThat(t.kcal()).isEqualTo(2640);
    }

    @Test
    void neverBelowBmr() {
        var p = new Person(Sex.FEMALE, 30, 50, 160, 1.2, Goal.LOSE);
        var t = TargetCalculator.compute(p);
        assertThat(t.kcal()).isGreaterThanOrEqualTo(t.bmr() - 5);
        assertThat(t.notes()).contains(TargetCalculator.NOTE_CLAMPED_TO_BMR);
    }

    @Test
    void netActivityExampleFromResearch() {
        // docs/research.md 11.3: girl 14 y, 40 kg, walking 20 min at METy 4.3 → gross ~73, net ~56 kcal.
        var p = new Person(Sex.FEMALE, 14, 40, 160, 1.5, Goal.MAINTAIN);
        assertThat(Energy.netActivityKcal(p, 4.3, 20)).isCloseTo(56.3, within(0.5));
    }
}
