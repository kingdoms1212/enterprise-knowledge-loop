package com.ekl.core.knowledge;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Knowledge candidates (design 3.6) and review-due knowledge (design 6.3.1) shown in My Work. */
public final class KnowledgeFollowUp {
    private KnowledgeFollowUp() {
    }

    public record IssueRef(UUID id, String title) {
    }

    /** A system suggestion to turn on AI knowledge for a representative Case. It never drafts or publishes. */
    public record Candidate(UUID id, String signal, List<IssueRef> issues, OffsetDateTime createdAt, long rowVersion,
                            boolean canPromote) {
    }

    public record Promote(@JsonProperty("issue_id") UUID issueId, @JsonProperty("expected_version") Long expectedVersion) {
    }

    public record Dismiss(String reason, @JsonProperty("expected_version") Long expectedVersion) {
    }

    public record ReviewDue(UUID knowledgeId, UUID versionId, String title, int versionNumber,
                            OffsetDateTime reviewDueAt, long rowVersion) {
    }

    public record ReviewComplete(@JsonProperty("next_review_at") OffsetDateTime nextReviewAt,
                                 @JsonProperty("expected_version") Long expectedVersion) {
    }
}
