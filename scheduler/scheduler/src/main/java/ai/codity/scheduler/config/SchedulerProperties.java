package ai.codity.scheduler.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "scheduler")
public class SchedulerProperties {
    private int concurrency = 8;
    private int batchSize = 10;
    private long pollMs = 500;
    private long heartbeatMs = 5000;
    private int leaseSeconds = 30;
    private int shutdownGraceSeconds = 25;

    public int getConcurrency() { return concurrency; }
    public void setConcurrency(int v) { this.concurrency = v; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int v) { this.batchSize = v; }
    public long getPollMs() { return pollMs; }
    public void setPollMs(long v) { this.pollMs = v; }
    public long getHeartbeatMs() { return heartbeatMs; }
    public void setHeartbeatMs(long v) { this.heartbeatMs = v; }
    public int getLeaseSeconds() { return leaseSeconds; }
    public void setLeaseSeconds(int v) { this.leaseSeconds = v; }
    public int getShutdownGraceSeconds() { return shutdownGraceSeconds; }
    public void setShutdownGraceSeconds(int v) { this.shutdownGraceSeconds = v; }
}
