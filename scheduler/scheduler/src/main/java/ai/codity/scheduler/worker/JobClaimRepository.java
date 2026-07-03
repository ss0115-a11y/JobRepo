package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.ClaimedJob;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * The queueing hot path. Everything here is a single atomic SQL statement so it
 * behaves correctly under many concurrent workers with no application locking.
 */
@Repository
public class JobClaimRepository {

    private final JdbcClient jdbc;

    public JobClaimRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * Atomically claim up to {@code limit} due jobs from a queue.
     *
     * FOR UPDATE SKIP LOCKED is the whole trick: each concurrent worker locks
     * and takes a DISJOINT set of rows instead of blocking on rows another
     * worker already holds. The UPDATE flips status in the same transaction, so
     * claimed rows immediately disappear from every other worker's scan.
     */
    private static final String CLAIM = """
            WITH claimed AS (
                SELECT id
                FROM jobs
                WHERE queue_id = :queueId
                  AND status   = 'queued'
                  AND run_at  <= now()
                ORDER BY priority DESC, run_at ASC, id ASC
                FOR UPDATE SKIP LOCKED
                LIMIT :limit
            )
            UPDATE jobs j
            SET status           = 'claimed',
                claimed_by       = :workerId,
                claimed_at       = now(),
                lease_expires_at = now() + make_interval(secs => :leaseSecs),
                attempts         = j.attempts + 1,
                updated_at       = now()
            FROM claimed c
            WHERE j.id = c.id
            RETURNING j.id, j.queue_id, j.job_type, j.payload::text AS payload,
                      j.attempts, j.max_attempts, j.retry_policy_id
            """;

    public List<ClaimedJob> claim(UUID queueId, UUID workerId, int limit, int leaseSeconds) {
        if (limit <= 0) return List.of();
        return jdbc.sql(CLAIM)
                .param("queueId", queueId)
                .param("workerId", workerId)
                .param("limit", limit)
                .param("leaseSecs", leaseSeconds)
                .query((rs, n) -> new ClaimedJob(
                        rs.getLong("id"),
                        (UUID) rs.getObject("queue_id"),
                        rs.getString("job_type"),
                        rs.getString("payload"),
                        rs.getInt("attempts"),
                        rs.getInt("max_attempts"),
                        (UUID) rs.getObject("retry_policy_id")))
                .list();
    }

    /** Cluster-wide count of in-flight jobs for a queue (enforces concurrency limit). */
    public long runningCount(UUID queueId) {
        return jdbc.sql("SELECT count(*) FROM jobs WHERE queue_id = :q AND status IN ('claimed','running')")
                .param("q", queueId)
                .query(Long.class)
                .single();
    }

    /** Extend the lease for the jobs this worker is currently running. */
    public void renewLease(List<Long> jobIds, int leaseSeconds) {
        if (jobIds.isEmpty()) return;
        jdbc.sql("""
                UPDATE jobs
                SET lease_expires_at = now() + make_interval(secs => :leaseSecs), updated_at = now()
                WHERE id IN (:ids) AND status IN ('claimed','running')
                """)
                .param("ids", jobIds)
                .param("leaseSecs", leaseSeconds)
                .update();
    }

    /** Reaper: return jobs whose worker died (lease expired) to the queue. */
    public int reapExpired() {
        return jdbc.sql("""
                UPDATE jobs
                SET status = 'queued', claimed_by = NULL, claimed_at = NULL,
                    lease_expires_at = NULL, updated_at = now()
                WHERE status IN ('claimed','running') AND lease_expires_at < now()
                """).update();
    }

    /** Promoter: make scheduled jobs eligible once their run_at has passed. */
    public int promoteScheduled() {
        return jdbc.sql("""
                UPDATE jobs SET status = 'queued', updated_at = now()
                WHERE status = 'scheduled' AND run_at <= now()
                """).update();
    }
}
