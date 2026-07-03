package ai.codity.scheduler.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record UpdateConcurrencyRequest(@Min(0) @Max(100000) int concurrencyLimit) {}
