package com.ekl.core.casework;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class CaseCollaboration {
    private CaseCollaboration() {}

    public record Request(@JsonProperty("department_id") UUID department, @JsonProperty("task_type") String type,
                          Boolean required, @JsonProperty("request_note") String note,
                          @JsonProperty("due_at") OffsetDateTime dueAt) {}

    public record Transition(@JsonProperty("expected_version") Long version, @JsonProperty("assignee_id") UUID assignee,
                             @JsonProperty("completion_note") String completion, String reason) {}

    public record Task(UUID id, UUID caseId, UUID departmentId, String department, String type, boolean required,
                       String status, String note, String completion, OffsetDateTime dueAt, UUID assignee,
                       long rowVersion, String lastReason) {}

    public record Department(UUID id, String name) {}

    public record Tasks(List<Task> items, boolean canRequest, boolean canManage, List<Department> departments) {}

    public record Opinion(String stance, String body) {}

    public record Action(String description) {}

    public record Reference(@JsonProperty("document_version_id") UUID document, @JsonProperty("knowledge_version_id") UUID knowledge,
                            @JsonProperty("usage_type") String usage, String reason) {}

    public record Entry(UUID id, String kind, String value, String text) {}

    public record Records(boolean canRespond, boolean canWrite, boolean canAddAction, List<Entry> entries) {}
}
