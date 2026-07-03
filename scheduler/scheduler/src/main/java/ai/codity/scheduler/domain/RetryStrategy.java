package ai.codity.scheduler.domain;

/** Mirrors the Postgres enum retry_strategy. */
public enum RetryStrategy {
    FIXED, LINEAR, EXPONENTIAL;

    public String db() { return name().toLowerCase(); }

    public static RetryStrategy fromDb(String v) {
        return valueOf(v.toUpperCase());
    }
}
