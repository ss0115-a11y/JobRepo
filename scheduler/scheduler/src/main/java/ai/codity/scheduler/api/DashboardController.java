package ai.codity.scheduler.api;

import ai.codity.scheduler.api.dto.UpdateConcurrencyRequest;
import ai.codity.scheduler.api.error.NotFoundException;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read models + queue controls that back the dashboard. Pause takes effect on
 * the workers' next poll tick (they only scan non-paused queues); in-flight
 * jobs are never interrupted — pause stops new claims, it doesn't kill work.
 */
@RestController
@RequestMapping("/api/v1")
public class DashboardController {

    private final DashboardRepository dashboard;
    private final QueueAdminRepository queueAdmin;

    public DashboardController(DashboardRepository dashboard, QueueAdminRepository queueAdmin) {
        this.dashboard = dashboard;
        this.queueAdmin = queueAdmin;
    }

    @GetMapping("/metrics/overview")
    public Map<String, Object> overview() { return dashboard.overview(); }

    @GetMapping("/queues")
    public List<DashboardRepository.QueueStats> queues() { return dashboard.queueStats(); }

    @PostMapping("/queues/{id}/pause")
    public ResponseEntity<Void> pause(@PathVariable UUID id) {
        if (!queueAdmin.setPaused(id, true)) throw new NotFoundException("queue not found: " + id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/queues/{id}/resume")
    public ResponseEntity<Void> resume(@PathVariable UUID id) {
        if (!queueAdmin.setPaused(id, false)) throw new NotFoundException("queue not found: " + id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/queues/{id}/concurrency")
    public ResponseEntity<Void> concurrency(@PathVariable UUID id,
                                            @Valid @RequestBody UpdateConcurrencyRequest req) {
        if (!queueAdmin.setConcurrency(id, req.concurrencyLimit()))
            throw new NotFoundException("queue not found: " + id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/workers")
    public List<DashboardRepository.WorkerRow> workers() { return dashboard.workers(); }

    @GetMapping("/jobs/{id}/executions")
    public List<DashboardRepository.ExecutionRow> executions(@PathVariable long id) {
        return dashboard.executionsForJob(id);
    }

    @GetMapping("/executions/{id}/logs")
    public List<DashboardRepository.LogRow> logs(@PathVariable long id) {
        return dashboard.logsForExecution(id);
    }
}
