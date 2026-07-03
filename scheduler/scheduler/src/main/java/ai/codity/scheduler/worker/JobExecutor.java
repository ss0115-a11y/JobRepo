package ai.codity.scheduler.worker;

import ai.codity.scheduler.domain.ClaimedJob;
import ai.codity.scheduler.domain.ExecutionStatus;
import ai.codity.scheduler.domain.RetryPolicy;
import ai.codity.scheduler.worker.handler.JobContext;
import ai.codity.scheduler.worker.handler.JobHandler;
import ai.codity.scheduler.worker.handler.JobHandlerRegistry;
import ai.codity.scheduler.ws.JobLifecycleEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Component
public class JobExecutor {

    private static final Logger log = LoggerFactory.getLogger(JobExecutor.class);
    private static final int MAX_ERR = 4000;

    private final JobRepository jobs;
    private final ExecutionRepository executions;
    private final DeadLetterRepository dlq;
    private final RetryPolicyRepository policies;
    private final JobHandlerRegistry registry;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher events;

    public JobExecutor(JobRepository jobs, ExecutionRepository executions, DeadLetterRepository dlq,
                       RetryPolicyRepository policies, JobHandlerRegistry registry,
                       ObjectMapper mapper, ApplicationEventPublisher events) {
        this.jobs = jobs;
        this.executions = executions;
        this.dlq = dlq;
        this.policies = policies;
        this.registry = registry;
        this.mapper = mapper;
        this.events = events;
    }

    /** Run a single attempt of a claimed job and record + broadcast the outcome. */
    public void execute(ClaimedJob job, UUID workerId) {
        int attempt = job.attempts(); // already incremented by claim = current attempt no.
        jobs.markRunning(job.id());
        long execId = executions.start(job.id(), workerId, attempt);
        Instant start = Instant.now();

        JsonNode payload = parse(job.payloadJson());
        JobContext ctx = new JobContext(execId, job.id(), attempt, payload, executions);
        JobHandler handler = registry.get(job.jobType());

        try {
            if (handler == null) throw new IllegalStateException("no handler for job_type=" + job.jobType());
            JsonNode result = handler.handle(ctx);
            long dur = Duration.between(start, Instant.now()).toMillis();
            executions.finish(execId, ExecutionStatus.SUCCEEDED, dur, null, null, toJson(result));
            jobs.markCompleted(job.id());
            publish(job, "completed", attempt, dur, null);
            log.debug("job {} completed in {}ms", job.id(), dur);
        } catch (Exception e) {
            long dur = Duration.between(start, Instant.now()).toMillis();
            String msg = truncate(e.getMessage());
            executions.finish(execId, ExecutionStatus.FAILED, dur, e.getClass().getSimpleName(), msg, null);

            if (attempt >= job.maxAttempts()) {
                jobs.markDeadLetter(job.id(), msg);
                dlq.insert(job.id(), job.queueId(), job.payloadJson(), attempt, msg);
                publish(job, "dead_letter", attempt, dur, msg);
                log.warn("job {} exhausted {} attempts -> DLQ ({})", job.id(), attempt, msg);
            } else {
                RetryPolicy policy = policies.findById(job.retryPolicyId()).orElse(RetryPolicy.DEFAULT);
                Duration delay = BackoffCalculator.nextDelay(policy, attempt);
                jobs.markForRetry(job.id(), delay.toSeconds(), msg);
                publish(job, "retry_scheduled", attempt, dur, msg);
                log.info("job {} failed attempt {}/{} -> retry in {}s",
                        job.id(), attempt, job.maxAttempts(), delay.toSeconds());
            }
        }
    }

    private void publish(ClaimedJob job, String event, int attempt, long durMs, String error) {
        events.publishEvent(new JobLifecycleEvent(
                Instant.now(), job.id(), job.queueId(), job.jobType(), event, attempt, durMs, error));
    }

    private JsonNode parse(String json) {
        try { return json == null ? null : mapper.readTree(json); }
        catch (Exception e) { return null; }
    }

    private String toJson(JsonNode node) { return node == null ? null : node.toString(); }

    private String truncate(String s) {
        if (s == null) return null;
        return s.length() <= MAX_ERR ? s : s.substring(0, MAX_ERR);
    }
}
