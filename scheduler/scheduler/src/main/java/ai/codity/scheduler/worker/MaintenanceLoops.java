package ai.codity.scheduler.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cluster-wide housekeeping. Each sweep runs under an advisory lock so exactly
 * one instance executes it per tick (idempotent even if that guarantee slips).
 */
@Component
public class MaintenanceLoops {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceLoops.class);

    private final JobClaimRepository jobs;
    private final AdvisoryLock lock;

    public MaintenanceLoops(JobClaimRepository jobs, AdvisoryLock lock) {
        this.jobs = jobs;
        this.lock = lock;
    }

    /** scheduled -> queued once run_at passes. */
    @Scheduled(fixedDelayString = "${scheduler.promote-ms:1000}")
    public void promote() {
        lock.runIfHeld(AdvisoryLock.PROMOTE_KEY, () -> {
            int n = jobs.promoteScheduled();
            if (n > 0) log.debug("promoted {} scheduled job(s) to queued", n);
        });
    }

    /** Recover jobs whose worker died (expired lease). */
    @Scheduled(fixedDelayString = "${scheduler.reap-ms:5000}")
    public void reap() {
        lock.runIfHeld(AdvisoryLock.REAP_KEY, () -> {
            int n = jobs.reapExpired();
            if (n > 0) log.warn("reaped {} job(s) from dead/stalled workers", n);
        });
    }
}
