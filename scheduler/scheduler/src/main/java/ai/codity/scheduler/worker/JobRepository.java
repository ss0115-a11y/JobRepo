package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.JobDetail;
import ai.codity.scheduler.domain.JobSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JobRepository {

    private final JdbcClient jdbc;

    public JobRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public long insert(UUID queueId, String jobType, String payloadJson, int priority,
                       String idempotencyKey, UUID retryPolicyId, int maxAttempts,
                       String status, Instant runAt) {
        Optional<Long> inserted = jdbc.sql("""
                INSERT INTO jobs (queue_id, job_type, payload, priority, idempotency_key,
                                  retry_policy_id, max_attempts, status, run_at)
                VALUES (:queueId, :jobType, CAST(:payload AS jsonb), :priority, :idem,
                        :policy, :maxAttempts, CAST(:status AS job_status), :runAt)
                ON CONFLICT (queue_id, idempotency_key) DO NOTHING
                RETURNING id
                """)
                .param("queueId", queueId).param("jobType", jobType).param("payload", payloadJson)
                .param("priority", priority).param("idem", idempotencyKey).param("policy", retryPolicyId)
                .param("maxAttempts", maxAttempts).param("status", status)
                .param("runAt", runAt == null ? null : runAt.atOffset(ZoneOffset.UTC))
                .query(Long.class).optional();

        if (inserted.isPresent()) return inserted.get();
        return jdbc.sql("SELECT id FROM jobs WHERE queue_id = :q AND idempotency_key = :k")
                .param("q", queueId).param("k", idempotencyKey).query(Long.class).single();
    }

    public void markRunning(long jobId) {
        jdbc.sql("UPDATE jobs SET status = 'running', updated_at = now() WHERE id = :id AND status = 'claimed'")
                .param("id", jobId).update();
    }

    public void markCompleted(long jobId) {
        jdbc.sql("UPDATE jobs SET status='completed', last_error=NULL, lease_expires_at=NULL, updated_at=now() WHERE id=:id")
                .param("id", jobId).update();
    }

    public void markForRetry(long jobId, long delaySeconds, String error) {
        jdbc.sql("""
                UPDATE jobs SET status='scheduled', run_at = now() + make_interval(secs => :secs),
                    last_error=:err, claimed_by=NULL, claimed_at=NULL, lease_expires_at=NULL, updated_at=now()
                WHERE id=:id
                """).param("secs", delaySeconds).param("err", error).param("id", jobId).update();
    }

    public void markDeadLetter(long jobId, String error) {
        jdbc.sql("UPDATE jobs SET status='dead_letter', last_error=:err, lease_expires_at=NULL, updated_at=now() WHERE id=:id")
                .param("err", error).param("id", jobId).update();
    }

    public boolean cancel(long jobId) {
        return jdbc.sql("UPDATE jobs SET status='cancelled', updated_at=now() WHERE id=:id AND status IN ('scheduled','queued')")
                .param("id", jobId).update() > 0;
    }

    public Optional<JobDetail> findById(long id) {
        return jdbc.sql("""
                SELECT id, queue_id, job_type, payload::text AS payload, priority, status::text AS status,
                       attempts, max_attempts, run_at, claimed_by, last_error, created_at, updated_at
                FROM jobs WHERE id = :id
                """)
                .param("id", id)
                .query((rs, n) -> new JobDetail(
                        rs.getLong("id"), (UUID) rs.getObject("queue_id"), rs.getString("job_type"),
                        rs.getString("payload"), rs.getInt("priority"), rs.getString("status"),
                        rs.getInt("attempts"), rs.getInt("max_attempts"),
                        ts(rs, "run_at"), (UUID) rs.getObject("claimed_by"),
                        rs.getString("last_error"), ts(rs, "created_at"), ts(rs, "updated_at")))
                .optional();
    }

    public List<JobSummary> list(UUID queueId, String statusFilter, int limit, int offset) {
        String sql = "SELECT id, job_type, status::text AS status, priority, attempts, max_attempts, " +
                     "run_at, created_at, last_error FROM jobs WHERE queue_id = :q";
        
        if (statusFilter != null && !statusFilter.isEmpty()) {
            sql += " AND status = CAST(:status AS job_status)";
        }
        sql += " ORDER BY created_at DESC LIMIT :limit OFFSET :offset";
        
        var spec = jdbc.sql(sql).param("q", queueId);
        if (statusFilter != null && !statusFilter.isEmpty()) {
            spec = spec.param("status", statusFilter);
        }
        
        return spec.param("limit", limit).param("offset", offset)
                   .query((rs, n) -> new JobSummary(
                           rs.getLong("id"), rs.getString("job_type"), rs.getString("status"),
                           rs.getInt("priority"), rs.getInt("attempts"), rs.getInt("max_attempts"),
                           ts(rs, "run_at"), ts(rs, "created_at"), rs.getString("last_error")))
                   .list();
    }

    public long count(UUID queueId, String statusFilter) {
        String sql = "SELECT count(*) FROM jobs WHERE queue_id = :q";
        if (statusFilter != null && !statusFilter.isEmpty()) {
            sql += " AND status = CAST(:status AS job_status)";
        }
        var spec = jdbc.sql(sql).param("q", queueId);
        if (statusFilter != null && !statusFilter.isEmpty()) {
            spec = spec.param("status", statusFilter);
        }
        return spec.query(Long.class).single();
    }

    private static Instant ts(ResultSet rs, String col) throws SQLException {
        OffsetDateTime odt = rs.getObject(col, OffsetDateTime.class);
        return odt == null ? null : odt.toInstant();
    }
}