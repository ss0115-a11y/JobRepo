package ai.codity.scheduler.api;

import ai.codity.scheduler.api.dto.CreateJobRequest;
import ai.codity.scheduler.api.dto.CreateJobResponse;
import ai.codity.scheduler.api.dto.PageResponse;
import ai.codity.scheduler.api.error.ConflictException;
import ai.codity.scheduler.api.error.NotFoundException;
import ai.codity.scheduler.domain.JobDetail;
import ai.codity.scheduler.domain.JobSummary;
import ai.codity.scheduler.worker.JobRepository;
import ai.codity.scheduler.worker.QueueRepository;
import ai.codity.scheduler.worker.RetryPolicyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class JobService {

    private final JobRepository jobs;
    private final QueueRepository queues;
    private final RetryPolicyRepository policies;

    public JobService(JobRepository jobs, QueueRepository queues, RetryPolicyRepository policies) {
        this.jobs = jobs;
        this.queues = queues;
        this.policies = policies;
    }

    @Transactional
    public CreateJobResponse create(UUID queueId, CreateJobRequest req) {
        if (!queues.exists(queueId)) throw new NotFoundException("queue not found: " + queueId);

        // Resolve the effective retry policy: explicit override, else queue default.
        UUID policyId = req.retryPolicyId() != null
                ? req.retryPolicyId()
                : queues.defaultRetryPolicyId(queueId).orElse(null);
        int maxAttempts = policies.maxAttemptsOrDefault(policyId);

        // Work out eligibility time and initial status.
        Instant now = Instant.now();
        Instant runAt = now;
        if (req.delaySeconds() != null && req.delaySeconds() > 0) {
            runAt = now.plusSeconds(req.delaySeconds());
        } else if (req.runAt() != null) {
            runAt = req.runAt();
        }
        String status = runAt.isAfter(now) ? "scheduled" : "queued";

        String payloadJson = req.payload() == null ? "{}" : req.payload().toString();
        int priority = req.priority() == null ? 0 : req.priority();

        long id = jobs.insert(queueId, req.jobType(), payloadJson, priority,
                req.idempotencyKey(), policyId, maxAttempts, status, runAt);
        return new CreateJobResponse(id, status);
    }

    @Transactional
    public List<CreateJobResponse> createBatch(UUID queueId, List<CreateJobRequest> reqs) {
        List<CreateJobResponse> out = new ArrayList<>(reqs.size());
        for (CreateJobRequest r : reqs) out.add(create(queueId, r));
        return out;
    }

    public PageResponse<JobSummary> list(UUID queueId, String status, int page, int size) {
        if (!queues.exists(queueId)) throw new NotFoundException("queue not found: " + queueId);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        List<JobSummary> items = jobs.list(queueId, status, safeSize, safePage * safeSize);
        long total = jobs.count(queueId, status);
        return new PageResponse<>(items, safePage, safeSize, total);
    }

    public JobDetail get(long id) {
        return jobs.findById(id).orElseThrow(() -> new NotFoundException("job not found: " + id));
    }

    public void cancel(long id) {
        jobs.findById(id).orElseThrow(() -> new NotFoundException("job not found: " + id));
        if (!jobs.cancel(id)) {
            throw new ConflictException("job " + id + " cannot be cancelled in its current state");
        }
    }
}
