package ai.codity.scheduler.domain;

import java.time.Instant;

public record JobSummary(
        long id, String jobType, String status, int priority,
        int attempts, int maxAttempts, Instant runAt, Instant createdAt, String lastError
) {}
