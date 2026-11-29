package com.ekl.core.job;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class JobOperations {
    private JobOperations() {}

    public record Job(UUID id, UUID resourceId, String resourceType, String event, String state, int attempts,
                      String error, OffsetDateTime createdAt, UUID version, String aggregateType) {}

    public record Distribution(UUID id, UUID version, String state, String trigger, int delivered, int failed,
                               int acknowledged, OffsetDateTime createdAt) {}

    public record Dashboard(List<Job> jobs, List<Distribution> distributions, boolean canRetry) {}

    public record Retry(String reason) {}
}
