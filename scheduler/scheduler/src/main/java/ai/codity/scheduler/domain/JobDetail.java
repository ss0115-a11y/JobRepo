package ai.codity.scheduler.domain;

import java.time.Instant;
import java.util.UUID;

public record JobDetail(
        long id, UUID queueId, String jobType, String payload, int priority, String status,
        int attempts, int maxAttempts, Instant runAt, UUID claimedBy,
        String lastError, Instant createdAt, Instant updatedAt
) {}
