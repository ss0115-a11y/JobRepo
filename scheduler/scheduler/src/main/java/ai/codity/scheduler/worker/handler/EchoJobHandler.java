package ai.codity.scheduler.worker.handler;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

/** Trivial demo handler: logs and echoes its payload back as the result. */
@Component
public class EchoJobHandler implements JobHandler {
    @Override public String type() { return "echo"; }

    @Override public JsonNode handle(JobContext ctx) {
        ctx.info("echo handling job " + ctx.jobId() + " (attempt " + ctx.attempt() + ")");
        return ctx.payload();
    }
}
