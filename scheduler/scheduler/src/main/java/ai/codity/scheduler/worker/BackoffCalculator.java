package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.RetryPolicy;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Computes the delay before the next retry.
 *   fixed:       base
 *   linear:      base * attempt
 *   exponential: base * multiplier^(attempt-1)
 * Result is capped at max_delay_sec. "Equal jitter" keeps half the delay and
 * randomizes the rest, so a batch of jobs that failed together doesn't retry in
 * a synchronized thundering herd.
 */
public final class BackoffCalculator {

    private BackoffCalculator() {}

    public static Duration nextDelay(RetryPolicy p, int attemptsSoFar) {
        double raw = switch (p.strategy()) {
            case FIXED       -> p.baseDelaySec();
            case LINEAR      -> (double) p.baseDelaySec() * attemptsSoFar;
            case EXPONENTIAL -> p.baseDelaySec() * Math.pow(p.backoffMultiplier(), Math.max(0, attemptsSoFar - 1));
        };
        raw = Math.min(raw, p.maxDelaySec());
        if (p.jitter() && raw > 0) {
            double half = raw / 2.0;
            raw = half + ThreadLocalRandom.current().nextDouble(0, half);
        }
        return Duration.ofSeconds(Math.max(0, Math.round(raw)));
    }
}
