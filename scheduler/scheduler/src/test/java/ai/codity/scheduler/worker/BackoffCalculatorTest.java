package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.RetryPolicy;
import ai.codity.scheduler.domain.RetryStrategy;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class BackoffCalculatorTest {

    private static RetryPolicy policy(RetryStrategy s, int base, int max, double mult, boolean jitter) {
        return new RetryPolicy(s, 5, base, max, mult, jitter);
    }

    @Test
    void fixedIsConstant() {
        RetryPolicy p = policy(RetryStrategy.FIXED, 10, 3600, 2.0, false);
        assertThat(BackoffCalculator.nextDelay(p, 1)).isEqualTo(Duration.ofSeconds(10));
        assertThat(BackoffCalculator.nextDelay(p, 4)).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void linearScalesWithAttempt() {
        RetryPolicy p = policy(RetryStrategy.LINEAR, 10, 3600, 2.0, false);
        assertThat(BackoffCalculator.nextDelay(p, 3)).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void exponentialDoublesAndCaps() {
        RetryPolicy p = policy(RetryStrategy.EXPONENTIAL, 10, 25, 2.0, false);
        assertThat(BackoffCalculator.nextDelay(p, 1)).isEqualTo(Duration.ofSeconds(10)); // 10*2^0
        assertThat(BackoffCalculator.nextDelay(p, 2)).isEqualTo(Duration.ofSeconds(20)); // 10*2^1
        assertThat(BackoffCalculator.nextDelay(p, 3)).isEqualTo(Duration.ofSeconds(25)); // 40 capped to 25
    }

    @Test
    void jitterStaysWithinHalfToFullOfComputed() {
        RetryPolicy p = policy(RetryStrategy.FIXED, 100, 3600, 2.0, true);
        for (int i = 0; i < 200; i++) {
            long s = BackoffCalculator.nextDelay(p, 1).toSeconds();
            assertThat(s).isBetween(50L, 100L);
        }
    }
}
