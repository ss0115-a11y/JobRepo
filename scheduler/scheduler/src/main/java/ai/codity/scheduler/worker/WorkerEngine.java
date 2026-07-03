package ai.codity.scheduler.worker;

import ai.codity.scheduler.config.SchedulerProperties;
import ai.codity.scheduler.domain.ClaimedJob;
import ai.codity.scheduler.ws.WorkerHeartbeatEvent;
import org.springframework.context.ApplicationEventPublisher;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A single worker process. Stateless and horizontally scalable: correctness
 * comes entirely from the atomic claim, so you scale throughput by running more
 * of these. Responsibilities:
 *   - poll: claim due jobs (respecting per-queue concurrency + local capacity)
 *   - heartbeat: prove liveness and renew leases on in-flight jobs
 *   - graceful shutdown: stop claiming, drain in-flight work, then deregister
 */
@Component
public class WorkerEngine {

    private static final Logger log = LoggerFactory.getLogger(WorkerEngine.class);

    private final JobClaimRepository claims;
    private final QueueRepository queues;
    private final WorkerRepository workers;
    private final JobExecutor executor;
    private final SchedulerProperties props;
    private final ApplicationEventPublisher events;

    // Jobs are I/O-bound, so run each on a virtual thread; the semaphore-like
    // capacity check in poll() bounds concurrency (we never claim more than free slots).
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<Long> inFlightIds = ConcurrentHashMap.newKeySet();
    private final AtomicInteger inFlight = new AtomicInteger();

    private volatile boolean draining = false;
    private UUID workerId;

    public WorkerEngine(JobClaimRepository claims, QueueRepository queues, WorkerRepository workers,
                        JobExecutor executor, SchedulerProperties props,
                        ApplicationEventPublisher events) {
        this.claims = claims;
        this.queues = queues;
        this.workers = workers;
        this.executor = executor;
        this.props = props;
        this.events = events;
    }

    @PostConstruct
    public void register() {
        this.workerId = workers.register(hostname(), pid(), props.getConcurrency());
        log.info("worker {} registered (concurrency={})", workerId, props.getConcurrency());
    }

    @Scheduled(fixedDelayString = "${scheduler.poll-ms:500}")
    public void poll() {
        if (draining || workerId == null) return;

        for (QueueRepository.QueueInfo q : queues.listActive()) {
            if (draining) break;

            int workerFree = props.getConcurrency() - inFlight.get();
            if (workerFree <= 0) return; // fully loaded; stop scanning queues

            long running = claims.runningCount(q.id());
            int queueFree = (int) Math.max(0, q.concurrencyLimit() - running);
            int toClaim = Math.min(Math.min(props.getBatchSize(), workerFree), queueFree);
            if (toClaim <= 0) continue;

            List<ClaimedJob> claimed = claims.claim(q.id(), workerId, toClaim, props.getLeaseSeconds());
            for (ClaimedJob job : claimed) {
                inFlight.incrementAndGet();
                inFlightIds.add(job.id());
                pool.submit(() -> {
                    try {
                        executor.execute(job, workerId);
                    } catch (Exception e) {
                        log.error("unhandled execution error for job {}", job.id(), e);
                    } finally {
                        inFlightIds.remove(job.id());
                        inFlight.decrementAndGet();
                    }
                });
            }
        }
    }

    @Scheduled(fixedDelayString = "${scheduler.heartbeat-ms:5000}")
    public void heartbeat() {
        if (workerId == null) return;
        String status = draining ? "draining" : "active";
        workers.heartbeat(workerId, status, inFlight.get());
        events.publishEvent(new WorkerHeartbeatEvent(java.time.Instant.now(), workerId, status, inFlight.get()));
        // Renew leases so long-running jobs aren't reaped out from under us.
        if (!inFlightIds.isEmpty()) {
            claims.renewLease(List.copyOf(inFlightIds), props.getLeaseSeconds());
        }
    }

    /**
     * Graceful shutdown. We stop claiming, let in-flight jobs finish within the
     * grace window, then deregister. If the window is exceeded, remaining leases
     * simply expire and the Reaper requeues those jobs elsewhere — so even a
     * hard kill never loses work.
     */
    @PreDestroy
    public void shutdown() throws InterruptedException {
        log.info("worker {} draining ({} in-flight)", workerId, inFlight.get());
        draining = true;
        if (workerId != null) workers.heartbeat(workerId, "draining", inFlight.get());

        pool.shutdown();
        boolean drained = pool.awaitTermination(props.getShutdownGraceSeconds(), TimeUnit.SECONDS);
        if (!drained) {
            log.warn("grace elapsed with {} in-flight; leases will expire -> Reaper requeues", inFlight.get());
            pool.shutdownNow();
        }
        if (workerId != null) workers.markDead(workerId);
        log.info("worker {} stopped (clean_drain={})", workerId, drained);
    }

    private static String hostname() {
        try { return InetAddress.getLocalHost().getHostName(); }
        catch (Exception e) { return "unknown"; }
    }

    private static int pid() {
        return (int) ProcessHandle.current().pid();
    }
}
