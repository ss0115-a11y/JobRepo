package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.RetryPolicy;
import ai.codity.scheduler.domain.RetryStrategy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class RetryPolicyRepository {

    private final JdbcClient jdbc;

    public RetryPolicyRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public Optional<RetryPolicy> findById(UUID id) {
        if (id == null) return Optional.empty();
        return jdbc.sql("""
                SELECT strategy::text AS strategy, max_attempts, base_delay_sec,
                       max_delay_sec, backoff_multiplier, jitter
                FROM retry_policies WHERE id = :id
                """)
                .param("id", id)
                .query((rs, n) -> new RetryPolicy(
                        RetryStrategy.fromDb(rs.getString("strategy")),
                        rs.getInt("max_attempts"),
                        rs.getInt("base_delay_sec"),
                        rs.getInt("max_delay_sec"),
                        rs.getDouble("backoff_multiplier"),
                        rs.getBoolean("jitter")))
                .optional();
    }

    /** Attempts cap snapshotted onto a job at insert time. */
    public int maxAttemptsOrDefault(UUID policyId) {
        return findById(policyId).map(RetryPolicy::maxAttempts).orElse(RetryPolicy.DEFAULT.maxAttempts());
    }
}
