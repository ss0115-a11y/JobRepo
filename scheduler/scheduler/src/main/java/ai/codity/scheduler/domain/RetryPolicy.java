package ai.codity.scheduler.domain;

/** Snapshot of a retry policy used by the backoff calculator. */
public record RetryPolicy(
        RetryStrategy strategy,
        int maxAttempts,
        int baseDelaySec,
        int maxDelaySec,
        double backoffMultiplier,
        boolean jitter
) {
    /** Applied when a job references no policy (or the policy was deleted). */
    public static final RetryPolicy DEFAULT =
            new RetryPolicy(RetryStrategy.EXPONENTIAL, 3, 10, 3600, 2.0, true);
}
