package ai.codity.scheduler.worker;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class DeadLetterRepository {

    private final JdbcClient jdbc;

    public DeadLetterRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void insert(long jobId, UUID queueId, String payloadSnapshotJson,
                       int totalAttempts, String finalError) {
        jdbc.sql("""
                INSERT INTO dead_letter_queue (job_id, queue_id, payload_snapshot, total_attempts, final_error)
                VALUES (:job, :queue, CAST(:payload AS jsonb), :attempts, :err)
                """)
                .param("job", jobId).param("queue", queueId).param("payload", payloadSnapshotJson)
                .param("attempts", totalAttempts).param("err", finalError)
                .update();
    }
}
