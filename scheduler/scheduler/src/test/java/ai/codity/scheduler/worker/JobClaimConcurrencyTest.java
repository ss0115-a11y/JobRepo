package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.ClaimedJob;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The core reliability guarantee: no matter how many workers claim at once, no
 * job is ever handed to two workers. Runs against a real PostgreSQL (Docker
 * required). This is the test that proves FOR UPDATE SKIP LOCKED works.
 */
@Testcontainers
class JobClaimConcurrencyTest {

    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    static JdbcClient jdbc;
    static JobClaimRepository repo;
    UUID queueId;
    UUID workerId;

    @BeforeAll
    static void migrate() {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(PG.getJdbcUrl());
        cfg.setUsername(PG.getUsername());
        cfg.setPassword(PG.getPassword());
        cfg.setMaximumPoolSize(16);
        DataSource ds = new HikariDataSource(cfg);
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(ds);
        repo = new JobClaimRepository(jdbc);
    }

    @BeforeEach
    void seed() {
        jdbc.sql("TRUNCATE jobs, queues, projects, organizations, workers CASCADE").update();
        UUID orgId = jdbc.sql("INSERT INTO organizations(name,slug) VALUES('o',:s) RETURNING id")
                .param("s", "org-" + UUID.randomUUID()).query(UUID.class).single();
        UUID projId = jdbc.sql("INSERT INTO projects(organization_id,name) VALUES(:o,'p') RETURNING id")
                .param("o", orgId).query(UUID.class).single();
        queueId = jdbc.sql("INSERT INTO queues(project_id,name,concurrency_limit) VALUES(:p,'q',100000) RETURNING id")
                .param("p", projId).query(UUID.class).single();
        workerId = jdbc.sql("INSERT INTO workers(hostname,status,concurrency) VALUES('h','active',8) RETURNING id")
                .query(UUID.class).single();
    }

    private void insertQueuedJobs(int n) {
        for (int i = 0; i < n; i++) {
            jdbc.sql("INSERT INTO jobs(queue_id,job_type,status,run_at) VALUES(:q,'echo','queued',now())")
                    .param("q", queueId).update();
        }
    }

    @Test
    void concurrentWorkersNeverDoubleClaim() throws Exception {
        int total = 500;
        int threads = 8;
        insertQueuedJobs(total);

        List<Long> claimed = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int t = 0; t < threads; t++) {
            futures.add(pool.submit(() -> {
                start.await();
                while (true) {
                    List<ClaimedJob> batch = repo.claim(queueId, workerId, 7, 30);
                    if (batch.isEmpty()) break;
                    batch.forEach(j -> claimed.add(j.id()));
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) f.get();
        pool.shutdown();

        // Final single-threaded drain, in case a thread saw a transient empty
        // while rows were momentarily locked mid-statement by another thread.
        while (true) {
            List<ClaimedJob> batch = repo.claim(queueId, workerId, 50, 30);
            if (batch.isEmpty()) break;
            batch.forEach(j -> claimed.add(j.id()));
        }

        // The critical property: every id claimed exactly once.
        assertThat(new HashSet<>(claimed)).hasSize(total);
        assertThat(claimed).hasSize(total);

        long inDb = jdbc.sql("SELECT count(*) FROM jobs WHERE status = 'claimed'")
                .query(Long.class).single();
        assertThat(inDb).isEqualTo(total);
    }

    @Test
    void reaperRequeuesExpiredLeases() {
        insertQueuedJobs(3);
        List<ClaimedJob> batch = repo.claim(queueId, workerId, 3, 30);
        assertThat(batch).hasSize(3);

        // Simulate the worker dying: force the leases into the past.
        jdbc.sql("UPDATE jobs SET lease_expires_at = now() - interval '1 second' WHERE status='claimed'").update();

        int reaped = repo.reapExpired();
        assertThat(reaped).isEqualTo(3);

        long queued = jdbc.sql("SELECT count(*) FROM jobs WHERE status='queued'").query(Long.class).single();
        assertThat(queued).isEqualTo(3);
    }

    @Test
    void promoterMakesScheduledJobsEligible() {
        jdbc.sql("""
                INSERT INTO jobs(queue_id,job_type,status,run_at)
                VALUES(:q,'echo','scheduled', now() - interval '1 second')
                """).param("q", queueId).update();

        int promoted = repo.promoteScheduled();
        assertThat(promoted).isEqualTo(1);
        assertThat(repo.claim(queueId, workerId, 10, 30)).hasSize(1);
    }
}
