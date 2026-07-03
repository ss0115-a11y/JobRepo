package ai.codity.scheduler.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record BatchCreateRequest(@NotEmpty @Valid List<CreateJobRequest> jobs) {}
