package ai.codity.scheduler.worker;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class QueueRepository {

    private final JdbcClient jdbc;

    public QueueRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public record QueueInfo(UUID id, int concurrencyLimit, Integer rateLimitPerSec) {}

    /** Non-paused queues the worker should poll. */
    public List<QueueInfo> listActive() {
        return jdbc.sql("""
                SELECT id, concurrency_limit, rate_limit_per_sec
                FROM queues WHERE NOT is_paused
                """)
                .query((rs, n) -> new QueueInfo(
                        (UUID) rs.getObject("id"),
                        rs.getInt("concurrency_limit"),
                        (Integer) rs.getObject("rate_limit_per_sec")))
                .list();
    }

    public boolean exists(UUID queueId) {
        return jdbc.sql("SELECT exists(SELECT 1 FROM queues WHERE id = :id)")
                .param("id", queueId).query(Boolean.class).single();
    }

    public Optional<UUID> defaultRetryPolicyId(UUID queueId) {
        return jdbc.sql("SELECT default_retry_policy_id FROM queues WHERE id = :id")
                .param("id", queueId)
                .query((rs, n) -> (UUID) rs.getObject("default_retry_policy_id"))
                .optional();
    }
}
