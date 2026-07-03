package ai.codity.scheduler.worker.handler;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A unit of work. Register one bean per job_type. Handlers MUST be idempotent:
 * the engine guarantees at-least-once delivery (a crashed worker's job is
 * re-run by the Reaper), so running twice must be safe.
 */
public interface JobHandler {
    /** The job_type this handler serves. */
    String type();

    /** Do the work. Return an optional JSON result. Throw to signal failure. */
    JsonNode handle(JobContext ctx) throws Exception;
}
