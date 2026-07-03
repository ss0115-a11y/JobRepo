package ai.codity.scheduler.domain;

import java.util.UUID;

/**
 * The projection returned by the atomic claim. attempts has already been
 * incremented by the claim, so it equals the current attempt number.
 */
public record ClaimedJob(
        long id,
        UUID queueId,
        String jobType,
        String payloadJson,
        int attempts,
        int maxAttempts,
        UUID retryPolicyId
) {}
