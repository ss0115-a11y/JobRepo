package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.ExecutionStatus;
import ai.codity.scheduler.domain.LogLevel;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class ExecutionRepository {

    private final JdbcClient jdbc;

    public ExecutionRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public long start(long jobId, UUID workerId, int attemptNumber) {
        return jdbc.sql("""
                INSERT INTO job_executions (job_id, worker_id, attempt_number, status, started_at)
                VALUES (:jobId, :workerId, :attempt, 'running', now())
                RETURNING id
                """)
                .param("jobId", jobId).param("workerId", workerId).param("attempt", attemptNumber)
                .query(Long.class).single();
    }

    public void finish(long execId, ExecutionStatus status, long durationMs,
                       String errorType, String errorMessage, String resultJson) {
        jdbc.sql("""
                UPDATE job_executions
                SET status = CAST(:status AS execution_status), finished_at = now(),
                    duration_ms = :dur, error_type = :etype, error_message = :emsg,
                    result = CAST(:result AS jsonb)
                WHERE id = :id
                """)
                .param("status", status.db()).param("dur", durationMs)
                .param("etype", errorType).param("emsg", errorMessage)
                .param("result", resultJson).param("id", execId)
                .update();
    }

    public void addLog(long execId, long jobId, LogLevel level, String message, String contextJson) {
        jdbc.sql("""
                INSERT INTO job_logs (job_execution_id, job_id, level, message, context)
                VALUES (:exec, :job, CAST(:level AS log_level), :msg, CAST(:ctx AS jsonb))
                """)
                .param("exec", execId).param("job", jobId).param("level", level.db())
                .param("msg", message).param("ctx", contextJson)
                .update();
    }
}
