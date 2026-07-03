package ai.codity.scheduler.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.UUID;

/**
 * Covers immediate, delayed, and scheduled(one-off) jobs:
 *   - immediate: no runAt / delaySeconds
 *   - delayed:   delaySeconds > 0
 *   - scheduled: runAt in the future
 * (Recurring/cron jobs are created via the schedules endpoint.)
 */
public record CreateJobRequest(
        @NotBlank String jobType,
        JsonNode payload,
        Integer priority,
        String idempotencyKey,
        Long delaySeconds,
        Instant runAt,
        UUID retryPolicyId
) {}
