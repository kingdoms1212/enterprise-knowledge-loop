package com.ekl.core.retrieval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class PipelineManagement {
    private PipelineManagement() {}

    public record Version(UUID id, String code, String backend) {}
    public record Run(UUID id, UUID pipeline, String task, String split, String verdict, Integer leaks,
                      Boolean securityPassed, OffsetDateTime finishedAt, String metrics, String criteria) {}
    public record History(UUID id, UUID version, UUID previous, String kind, UUID run, String reason, OffsetDateTime time) {}
    public record Overview(UUID active, List<Version> pipelines, List<Run> runs, List<History> history) {}
    public record Switch(@JsonProperty("gate_eval_run_id") UUID run, String reason,
                         @JsonProperty("expected_active_version") UUID expectedActive) {}
}
