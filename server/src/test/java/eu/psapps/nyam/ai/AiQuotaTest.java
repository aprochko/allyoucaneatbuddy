package eu.psapps.nyam.ai;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import eu.psapps.nyam.common.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AiQuotaTest {

    @Test
    void refusesOverTheDailyLimitAndOffTopicWeighsMore() {
        var quota = new AiQuota(12);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        quota.take(a);
        quota.offTopic(a, "test"); // 10 used
        quota.take(a);
        quota.take(a); // 12
        assertThatThrownBy(() -> quota.take(a)).isInstanceOf(ApiException.class).hasMessageContaining("ai_limit");
        assertThatCode(() -> quota.take(b)).doesNotThrowAnyException();
    }
}
