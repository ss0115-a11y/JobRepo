package ai.codity.scheduler.domain;

/** Mirrors the Postgres enum job_status (stored lower-case). */
public enum JobStatus {
    SCHEDULED, QUEUED, CLAIMED, RUNNING, COMPLETED, FAILED, DEAD_LETTER, CANCELLED;

    public String db() { return name().toLowerCase(); }
}
