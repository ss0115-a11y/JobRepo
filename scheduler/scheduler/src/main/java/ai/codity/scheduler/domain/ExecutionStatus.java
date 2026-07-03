package ai.codity.scheduler.domain;

/** Mirrors the Postgres enum execution_status. */
public enum ExecutionStatus {
    RUNNING, SUCCEEDED, FAILED, TIMED_OUT;

    public String db() { return name().toLowerCase(); }
}
