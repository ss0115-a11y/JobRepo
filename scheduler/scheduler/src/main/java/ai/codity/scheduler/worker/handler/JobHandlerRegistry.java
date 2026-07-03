package ai.codity.scheduler.worker.handler;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Resolves a job_type to its handler. All JobHandler beans self-register. */
@Component
public class JobHandlerRegistry {

    private final Map<String, JobHandler> handlers;

    public JobHandlerRegistry(List<JobHandler> beans) {
        this.handlers = beans.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    }

    public JobHandler get(String type) { return handlers.get(type); }
}
