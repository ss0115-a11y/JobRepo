package ai.codity.scheduler.ws;

import ai.codity.scheduler.api.DashboardRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Two sources feed /ws/metrics:
 *  1. push  — engine events (job outcomes, heartbeats) forwarded the moment they happen
 *  2. tick  — a 2s snapshot of aggregate gauges (throughput, depth, capacity)
 * The dashboard needs no polling loop at all.
 */
@Component
public class MetricsBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(MetricsBroadcaster.class);

    private final MetricsSocketHandler socket;
    private final DashboardRepository dashboard;
    private final ObjectMapper mapper;

    public MetricsBroadcaster(MetricsSocketHandler socket, DashboardRepository dashboard, ObjectMapper mapper) {
        this.socket = socket;
        this.dashboard = dashboard;
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${scheduler.metrics-broadcast-ms:2000}")
    public void tick() {
        if (socket.clientCount() == 0) return; // don't query for nobody
        send(Map.of("type", "metrics", "data", dashboard.overview()));
    }

    @EventListener
    public void onJobEvent(JobLifecycleEvent e) {
        if (socket.clientCount() == 0) return;
        send(Map.of("type", "job_event", "data", e));
    }

    @EventListener
    public void onHeartbeat(WorkerHeartbeatEvent e) {
        if (socket.clientCount() == 0) return;
        send(Map.of("type", "heartbeat", "data", e));
    }

    private void send(Object payload) {
        try {
            socket.broadcast(mapper.writeValueAsString(payload));
        } catch (Exception ex) {
            log.warn("ws serialize failed: {}", ex.getMessage());
        }
    }
}
