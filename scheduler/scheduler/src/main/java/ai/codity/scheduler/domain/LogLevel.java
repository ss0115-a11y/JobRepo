package ai.codity.scheduler.domain;

public enum LogLevel {
    DEBUG, INFO, WARN, ERROR;
    public String db() { return name().toLowerCase(); }
}
