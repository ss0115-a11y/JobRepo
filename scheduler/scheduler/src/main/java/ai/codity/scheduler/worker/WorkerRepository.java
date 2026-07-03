package ai.codity.scheduler.worker;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class WorkerRepository {

    private final JdbcClient jdbc;

    public WorkerRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public UUID register(String hostname, int pid, int concurrency) {
        return jdbc.sql("""
                INSERT INTO workers (hostname, pid, status, concurrency, last_heartbeat_at, registered_at)
                VALUES (:host, :pid, 'active', :conc, now(), now())
                RETURNING id
                """)
                .param("host", hostname).param("pid", pid).param("conc", concurrency)
                .query(UUID.class).single();
    }

    public void heartbeat(UUID workerId, String status, int activeJobs) {
        jdbc.sql("""
                UPDATE workers SET last_heartbeat_at = now(), status = CAST(:status AS worker_status)
                WHERE id = :id
                """).param("status", status).param("id", workerId).update();
        jdbc.sql("""
                INSERT INTO worker_heartbeats (worker_id, ts, active_jobs)
                VALUES (:id, now(), :active)
                """).param("id", workerId).param("active", activeJobs).update();
    }

    public void markDead(UUID workerId) {
        jdbc.sql("UPDATE workers SET status = 'dead', last_heartbeat_at = now() WHERE id = :id")
                .param("id", workerId).update();
    }
}
