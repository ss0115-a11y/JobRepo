package ai.codity.scheduler.ws;

import java.time.Instant;
import java.util.UUID;

/** Fired on every worker heartbeat tick. */
public record WorkerHeartbeatEvent(
        Instant ts,
        UUID workerId,
        String status,
        int activeJobs
) {}
