package ai.codity.scheduler.api;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class DashboardRepository {

    private final JdbcClient jdbc;

    public DashboardRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** Snapshot of the gauges the health ribbon shows. One round trip. */
    public Map<String, Object> overview() {
        return jdbc.sql("""
                SELECT
                  (SELECT count(*) FROM job_executions
                    WHERE finished_at > now() - interval '60 seconds'
                      AND status = 'succeeded')                        AS completed_60s,
                  (SELECT count(*) FROM jobs WHERE status = 'queued')   AS queued,
                  (SELECT count(*) FROM jobs WHERE status = 'scheduled')AS scheduled,
                  (SELECT count(*) FROM jobs WHERE status IN ('claimed','running')) AS in_flight,
                  (SELECT count(*) FROM jobs WHERE status = 'dead_letter')          AS dlq,
                  (SELECT count(*) FROM workers
                    WHERE status = 'active'
                      AND last_heartbeat_at > now() - interval '15 seconds')        AS workers_active,
                  (SELECT count(*) FROM workers WHERE status = 'draining')          AS workers_draining,
                  (SELECT coalesce(sum(concurrency),0) FROM workers
                    WHERE status = 'active'
                      AND last_heartbeat_at > now() - interval '15 seconds')        AS capacity
                """)
                .query((rs, n) -> {
                    long completed60 = rs.getLong("completed_60s");
                    return Map.<String, Object>of(
                            "ts", Instant.now().toString(),
                            "jobsPerSec", Math.round(completed60 / 60.0 * 100.0) / 100.0,
                            "queued", rs.getLong("queued"),
                            "scheduled", rs.getLong("scheduled"),
                            "inFlight", rs.getLong("in_flight"),
                            "dlq", rs.getLong("dlq"),
                            "workersActive", rs.getLong("workers_active"),
                            "workersDraining", rs.getLong("workers_draining"),
                            "capacity", rs.getLong("capacity"));
                })
                .single();
    }

    public record QueueStats(UUID id, String name, int concurrencyLimit, Integer rateLimitPerSec,
                             boolean isPaused, long queued, long scheduled, long inFlight,
                             long completed, long failed, long dlq) {}

    /** Queue list with live per-status counts, for the queue controller. */
    public List<QueueStats> queueStats() {
        return jdbc.sql("""
                SELECT q.id, q.name, q.concurrency_limit, q.rate_limit_per_sec, q.is_paused,
                       count(j.id) FILTER (WHERE j.status = 'queued')                 AS queued,
                       count(j.id) FILTER (WHERE j.status = 'scheduled')              AS scheduled,
                       count(j.id) FILTER (WHERE j.status IN ('claimed','running'))   AS in_flight,
                       count(j.id) FILTER (WHERE j.status = 'completed')              AS completed,
                       count(j.id) FILTER (WHERE j.status = 'failed')                 AS failed,
                       count(j.id) FILTER (WHERE j.status = 'dead_letter')            AS dlq
                FROM queues q
                LEFT JOIN jobs j ON j.queue_id = q.id
                GROUP BY q.id
                ORDER BY q.name
                """)
                .query((rs, n) -> new QueueStats(
                        (UUID) rs.getObject("id"), rs.getString("name"),
                        rs.getInt("concurrency_limit"), (Integer) rs.getObject("rate_limit_per_sec"),
                        rs.getBoolean("is_paused"), rs.getLong("queued"), rs.getLong("scheduled"),
                        rs.getLong("in_flight"), rs.getLong("completed"), rs.getLong("failed"),
                        rs.getLong("dlq")))
                .list();
    }

    public record WorkerRow(UUID id, String hostname, Integer pid, String status,
                            int concurrency, Instant lastHeartbeatAt, boolean alive) {}

    public List<WorkerRow> workers() {
        return jdbc.sql("""
                SELECT id, hostname, pid, status::text AS status, concurrency, last_heartbeat_at,
                       (last_heartbeat_at > now() - interval '15 seconds') AS alive
                FROM workers
                ORDER BY registered_at DESC
                LIMIT 100
                """)
                .query((rs, n) -> new WorkerRow(
                        (UUID) rs.getObject("id"), rs.getString("hostname"),
                        (Integer) rs.getObject("pid"), rs.getString("status"),
                        rs.getInt("concurrency"), ts(rs, "last_heartbeat_at"),
                        rs.getBoolean("alive")))
                .list();
    }

    public record ExecutionRow(long id, int attemptNumber, String status, Instant startedAt,
                               Instant finishedAt, Integer durationMs, String errorType,
                               String errorMessage, String result) {}

    public List<ExecutionRow> executionsForJob(long jobId) {
        return jdbc.sql("""
                SELECT id, attempt_number, status::text AS status, started_at, finished_at,
                       duration_ms, error_type, error_message, result::text AS result
                FROM job_executions WHERE job_id = :id ORDER BY attempt_number DESC
                """)
                .param("id", jobId)
                .query((rs, n) -> new ExecutionRow(
                        rs.getLong("id"), rs.getInt("attempt_number"), rs.getString("status"),
                        ts(rs, "started_at"), ts(rs, "finished_at"),
                        (Integer) rs.getObject("duration_ms"), rs.getString("error_type"),
                        rs.getString("error_message"), rs.getString("result")))
                .list();
    }

    public record LogRow(long id, Instant ts, String level, String message) {}

    public List<LogRow> logsForExecution(long executionId) {
        return jdbc.sql("""
                SELECT id, ts, level::text AS level, message
                FROM job_logs WHERE job_execution_id = :id ORDER BY ts ASC LIMIT 500
                """)
                .param("id", executionId)
                .query((rs, n) -> new LogRow(rs.getLong("id"), ts(rs, "ts"),
                        rs.getString("level"), rs.getString("message")))
                .list();
    }

    private static Instant ts(ResultSet rs, String col) throws SQLException {
        OffsetDateTime odt = rs.getObject(col, OffsetDateTime.class);
        return odt == null ? null : odt.toInstant();
    }
}
