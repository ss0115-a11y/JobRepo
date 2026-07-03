package ai.codity.scheduler.worker.handler;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Demo handler for exercising the retry/DLQ path visibly on the dashboard.
 * Payload: {"failRate": 0.7, "workMs": 400}
 *   failRate — probability an attempt throws (default 0.5)
 *   workMs   — simulated work duration (default 250)
 */
@Component
public class FlakyJobHandler implements JobHandler {

    @Override public String type() { return "flaky"; }

    @Override public JsonNode handle(JobContext ctx) throws Exception {
        double failRate = ctx.payload() != null && ctx.payload().has("failRate")
                ? ctx.payload().get("failRate").asDouble() : 0.5;
        long workMs = ctx.payload() != null && ctx.payload().has("workMs")
                ? ctx.payload().get("workMs").asLong() : 250;

        ctx.info("flaky attempt " + ctx.attempt() + " (failRate=" + failRate + ")");
        Thread.sleep(workMs);

        if (ThreadLocalRandom.current().nextDouble() < failRate) {
            ctx.error("simulated failure on attempt " + ctx.attempt());
            throw new RuntimeException("simulated failure (failRate=" + failRate + ")");
        }
        ctx.info("flaky succeeded on attempt " + ctx.attempt());
        return ctx.payload();
    }
}
