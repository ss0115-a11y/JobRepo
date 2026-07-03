package ai.codity.scheduler.worker.handler;

import ai.codity.scheduler.domain.LogLevel;
import ai.codity.scheduler.worker.ExecutionRepository;
import com.fasterxml.jackson.databind.JsonNode;

/** Everything a handler needs, plus a logger that persists to job_logs. */
public class JobContext {
    private final long executionId;
    private final long jobId;
    private final int attempt;
    private final JsonNode payload;
    private final ExecutionRepository executions;

    public JobContext(long executionId, long jobId, int attempt,
                      JsonNode payload, ExecutionRepository executions) {
        this.executionId = executionId;
        this.jobId = jobId;
        this.attempt = attempt;
        this.payload = payload;
        this.executions = executions;
    }

    public long jobId() { return jobId; }
    public int attempt() { return attempt; }
    public JsonNode payload() { return payload; }

    public void info(String msg)  { executions.addLog(executionId, jobId, LogLevel.INFO, msg, null); }
    public void warn(String msg)  { executions.addLog(executionId, jobId, LogLevel.WARN, msg, null); }
    public void error(String msg) { executions.addLog(executionId, jobId, LogLevel.ERROR, msg, null); }
}
