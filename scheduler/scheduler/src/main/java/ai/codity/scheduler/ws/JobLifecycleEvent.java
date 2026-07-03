package ai.codity.scheduler.ws;

import java.time.Instant;
import java.util.UUID;

/** Fired by the executor whenever a job attempt reaches a terminal outcome. */
public record JobLifecycleEvent(
        Instant ts,
        long jobId,
        UUID queueId,
        String jobType,
        String event,      // completed | retry_scheduled | dead_letter
        int attempt,
        long durationMs,
        String error
) {}
