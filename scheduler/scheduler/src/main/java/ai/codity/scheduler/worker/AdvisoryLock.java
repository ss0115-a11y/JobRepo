package ai.codity.scheduler.worker;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Distributed locking via pg_try_advisory_xact_lock. Only the instance that
 * wins the lock runs the sweep; the lock auto-releases at transaction end. This
 * makes the Reaper/Promoter/Scheduler effectively singletons across a cluster
 * without any extra coordination service.
 */
@Component
public class AdvisoryLock {

    public static final long PROMOTE_KEY   = 8001;
    public static final long REAP_KEY      = 8002;
    public static final long SCHEDULER_KEY = 8003;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    public AdvisoryLock(JdbcClient jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** Runs {@code work} in a transaction only if this instance holds the lock. */
    public void runIfHeld(long key, Runnable work) {
        tx.executeWithoutResult(status -> {
            Boolean held = jdbc.sql("SELECT pg_try_advisory_xact_lock(:k)")
                    .param("k", key).query(Boolean.class).single();
            if (Boolean.TRUE.equals(held)) {
                work.run();
            }
        });
    }
}
