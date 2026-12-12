package eu.psapps.nyam.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class AiUsageTest {

    @Test
    void costByModel() {
        // Sonnet 5.5: $2 in, $10 out per million tokens.
        assertThat(AiUsage.cost("claude-sonnet-5-5", 1_000_000, 100_000, 0, 0)).isCloseTo(3.0, within(1e-9));
        // Opus 5.5 with cache reads at a tenth.
        assertThat(AiUsage.cost("claude-opus-5-5", 0, 0, 1_000_000, 0)).isCloseTo(0.4, within(1e-9));
        assertThat(AiUsage.cost("claude-haiku-5-5", 1_000_000, 0, 0, 0)).isCloseTo(0.1, within(1e-9));
        assertThat(AiUsage.cost("", 1000, 1000, 0, 0)).isZero();
    }
}
