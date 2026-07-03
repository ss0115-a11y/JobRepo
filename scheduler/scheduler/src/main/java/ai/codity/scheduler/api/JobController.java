package ai.codity.scheduler.api;

import ai.codity.scheduler.api.dto.BatchCreateRequest;
import ai.codity.scheduler.api.dto.CreateJobRequest;
import ai.codity.scheduler.api.dto.CreateJobResponse;
import ai.codity.scheduler.api.dto.PageResponse;
import ai.codity.scheduler.domain.JobDetail;
import ai.codity.scheduler.domain.JobSummary;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class JobController {

    private final JobService service;

    public JobController(JobService service) { this.service = service; }

    /** Create a single job (immediate / delayed / scheduled one-off). */
    @PostMapping("/queues/{queueId}/jobs")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateJobResponse create(@PathVariable UUID queueId,
                                    @Valid @RequestBody CreateJobRequest req) {
        return service.create(queueId, req);
    }

    /** Create many jobs atomically in one request. */
    @PostMapping("/queues/{queueId}/jobs/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public List<CreateJobResponse> createBatch(@PathVariable UUID queueId,
                                               @Valid @RequestBody BatchCreateRequest req) {
        return service.createBatch(queueId, req.jobs());
    }

    /** List jobs in a queue with optional status filter and pagination. */
    @GetMapping("/queues/{queueId}/jobs")
    public PageResponse<JobSummary> list(@PathVariable UUID queueId,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return service.list(queueId, status, page, size);
    }

    @GetMapping("/jobs/{id}")
    public JobDetail get(@PathVariable long id) {
        return service.get(id);
    }

    @PostMapping("/jobs/{id}/cancel")
    public ResponseEntity<Void> cancel(@PathVariable long id) {
        service.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
