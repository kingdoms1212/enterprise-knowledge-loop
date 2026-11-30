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

    /** Published knowledge that collected "needs improvement" feedback from several people (IMPROVEMENT_FEEDBACK). */
    public record KnowledgeRef(UUID knowledgeId, UUID versionId, String title, int versionNumber, int feedbackCount,
                               List<String> reasons) {
    }

    /**
     * A system suggestion. Issue signals point to a representative issue to keep as knowledge; IMPROVEMENT_FEEDBACK
     * points to published knowledge to revise. It never drafts or publishes by itself.
     */
    public record Candidate(UUID id, String signal, List<IssueRef> issues, KnowledgeRef knowledge,
                            OffsetDateTime createdAt, long rowVersion, boolean canPromote) {
    }

    /** issue_id for issue signals; knowledge_id and version_id of the revision draft for IMPROVEMENT_FEEDBACK. */
    public record Promoted(@JsonProperty("issue_id") UUID issueId, @JsonProperty("knowledge_id") UUID knowledgeId,
                           @JsonProperty("version_id") UUID versionId, @JsonProperty("row_version") long rowVersion) {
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
