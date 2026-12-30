// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S008] 2026-11-29 합의 부서 열람자가 없는 지식 상신 차단
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S016] 2026-11-29 승인 대상에 실제 배포 대상 해시 포함
// [S018] 2026-11-29 지식 상신 회수
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
package com.ekl.core.knowledge.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.KnowledgeReview.Pending;
import com.ekl.core.knowledge.KnowledgeReview.Version;

public interface KnowledgeReviewDao {
    Optional<Version> lockVersion(UUID organization, UUID knowledge, UUID version);
    Optional<Pending> step(UUID organization, UUID step);
    Optional<Pending> stepForVersion(UUID organization, UUID version, UUID assignment);
    boolean decidedByPerson(UUID line, UUID actor);
    byte[] caseSourceHash(UUID version);
    void agree(Pending step, UUID actor, String reason);
    boolean earlierStepsDone(UUID line);
    void verifyOutcome(UUID version, UUID actor);
    boolean samePerson(UUID first, UUID second);
    byte[] documentSourceHash(UUID version);
    UUID submit(UUID organization, Version version, UUID author, byte[] sources, byte[] targets,
                List<com.ekl.core.knowledge.KnowledgeReview.Adjustment> adds,
                List<com.ekl.core.knowledge.KnowledgeReview.Adjustment> excludes);

    /** Departments that would get an automatic agreement step (completed collaboration of the origin issue). */
    List<com.ekl.core.knowledge.KnowledgeReview.LineDepartment> automaticAgreements(UUID version);

    List<com.ekl.core.knowledge.KnowledgeReview.LineDepartment> activeDepartments(UUID organization);
    boolean matchesSubmission(Version version, byte[] sources, byte[] targets);
    void recordDecision(Version version, Pending step, UUID actor, String decision, String reason);

    /** A rejected issue draft turns the issue's knowledge setting off ("반려됨", design 6.3.3, review P3-4). */
    void rejectIssueKnowledge(UUID organization, UUID version, UUID actor);

    /** True when the version was drafted from an issue whose knowledge setting is off (rejected, not turned on again). */
    boolean issueKnowledgeOff(UUID version);
    List<UUID> agreementDepartments(UUID finalStep);

    boolean hasPlaceholder(UUID version, String marker);

    byte[] plannedTargetsHash(UUID version);

    java.util.Optional<UUID> openLine(UUID version);

    void withdraw(Version version, UUID line, UUID actor, String reason);

    List<SessionContext> approvers(UUID organization, UUID department, UUID drafter);
}
