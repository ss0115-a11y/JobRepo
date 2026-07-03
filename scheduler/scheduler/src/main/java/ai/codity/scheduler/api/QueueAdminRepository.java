package ai.codity.scheduler.api;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class QueueAdminRepository {

    private final JdbcClient jdbc;

    public QueueAdminRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public boolean setPaused(UUID queueId, boolean paused) {
        return jdbc.sql("UPDATE queues SET is_paused = :p, updated_at = now() WHERE id = :id")
                .param("p", paused).param("id", queueId).update() > 0;
    }

    public boolean setConcurrency(UUID queueId, int limit) {
        return jdbc.sql("UPDATE queues SET concurrency_limit = :c, updated_at = now() WHERE id = :id")
                .param("c", limit).param("id", queueId).update() > 0;
    }
}
