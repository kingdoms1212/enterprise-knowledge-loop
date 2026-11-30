package com.ekl.core.knowledge.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.knowledge.KnowledgeFollowUp;

public interface KnowledgeFollowUpDao {
    /** Groups of recently closed Cases that repeat the same type and product without a knowledge reference. */
    List<List<UUID>> repeatedWithoutEvidence(int days, int threshold);

    /** Recently closed Cases with related-department tasks whose AI knowledge setting stayed off. */
    List<UUID> collaborationWithoutKnowledge(int days);

    void createCandidate(String signal, List<UUID> cases);

    /** Active published versions with "needs improvement" feedback from at least threshold people in the window. */
    List<UUID> improvementTargets(int days, int threshold);

    void createImprovementCandidate(UUID version);

    Optional<KnowledgeFollowUp.KnowledgeRef> candidateKnowledge(UUID version);

    void promoteRevision(UUID candidate, long version, UUID revision);

    Optional<UUID> assignmentDepartment(UUID organization, UUID assignment);

    List<Row> openCandidates(UUID organization, UUID department);

    List<KnowledgeFollowUp.IssueRef> candidateIssues(UUID candidate);

    Optional<Row> lockCandidate(UUID organization, UUID candidate);

    void promote(UUID candidate, long version, UUID issueId);

    void dismiss(UUID candidate, long version, String reason);

    List<KnowledgeFollowUp.ReviewDue> reviewDue(UUID organization, UUID department);

    Optional<KnowledgeFollowUp.ReviewDue> lockReviewDue(UUID organization, UUID knowledge, UUID version);

    void completeReview(UUID version, long expected, OffsetDateTime next, UUID actor, UUID organization);

    record Row(UUID id, String signal, UUID department, String status, OffsetDateTime createdAt, long rowVersion,
               UUID knowledgeVersion) {
    }
}
