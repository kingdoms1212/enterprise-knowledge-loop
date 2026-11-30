// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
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
