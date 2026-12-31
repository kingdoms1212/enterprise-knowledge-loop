// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
package com.ekl.core.knowledge.blo;

import com.ekl.core.knowledge.KnowledgeFollowUpRow;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.core.knowledge.dao.KnowledgeFollowUpDao;
import com.ekl.common.support.CommandLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Design 3.6 and 4.4.1: knowledge candidates are found by a periodic job (never on screen open), shown only to people
 * who can read every Case in the group, and never draft or publish anything by themselves. Review-due knowledge stays
 * searchable; the owner department confirms it or creates a new version.
 */
@Component
class KnowledgeFollowUpBloImpl implements KnowledgeFollowUpBlo {
    private static final String TYPE = "KNOWLEDGE_VERSION";
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final KnowledgeFollowUpDao dao;
    private final KnowledgeDao knowledge;
    private final AuditDao audit;
    private final int windowDays;
    private final int repeatThreshold;
    private final int reviewDays;
    private final int improvementThreshold;
    private final KnowledgeRevisionBlo revisions;

    KnowledgeFollowUpBloImpl(AuthorizationBlo auth, CommandBlo commands,
                             KnowledgeFollowUpDao dao, KnowledgeDao knowledge, AuditDao audit,
                             @Value("${ekl.knowledge-candidates.window-days:30}") int windowDays,
                             @Value("${ekl.knowledge-candidates.repeat-threshold:3}") int repeatThreshold,
                             @Value("${ekl.knowledge.review-days:180}") int reviewDays,
                             @Value("${ekl.knowledge-candidates.improvement-threshold:2}") int improvementThreshold,
                             KnowledgeRevisionBlo revisions) {
        this.improvementThreshold = improvementThreshold;
        this.revisions = revisions;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.knowledge = knowledge;
        this.audit = audit;
        this.windowDays = windowDays;
        this.repeatThreshold = repeatThreshold;
        this.reviewDays = reviewDays;
    }

    @Override
    public int detect() {
        int created = 0;
        for (var group : dao.repeatedWithoutEvidence(windowDays, repeatThreshold)) {
            dao.createCandidate("NO_EVIDENCE_REPEAT", group);
            created++;
        }
        for (var issueId : dao.collaborationWithoutKnowledge(windowDays)) {
            dao.createCandidate("MULTI_DEPT", List.of(issueId));
            created++;
        }
        for (var version : dao.improvementTargets(windowDays, improvementThreshold)) {
            dao.createImprovementCandidate(version);
            created++;
        }
        return created;
    }

    @Override
    public List<KnowledgeFollowUp.Candidate> candidates(SessionContext session) {
        var department = department(session);
        if (department == null) return List.of();
        boolean mayPromote = auth.hasRole(session, "DECIDE", department) && auth.hasRole(session, "CREATE", department);
        return dao.openCandidates(session.organizationId(), department).stream().map(row -> {
            var cases = dao.candidateIssues(row.id());
            var knowledge = row.knowledgeVersion() == null ? null
                    : dao.candidateKnowledge(row.knowledgeVersion()).orElse(null);
            if (row.knowledgeVersion() != null && (knowledge == null || !readable(session, row.knowledgeVersion(), TYPE))) {
                return null;
            }
            boolean promote = knowledge != null ? revisions.mayRevise(session, knowledge.versionId(), row.department())
                    : mayPromote;
            return cases.stream().allMatch(item -> readable(session, item.id(), "ISSUE"))
                    ? new KnowledgeFollowUp.Candidate(row.id(), row.signal(), cases, knowledge, row.createdAt(),
                            row.rowVersion(), promote)
                    : null;
        }).filter(java.util.Objects::nonNull).toList();
    }

    @Override
    public KnowledgeFollowUp.Promoted promote(SessionContext session, UUID id, KnowledgeFollowUp.Promote input) {
        var row = lockedCandidate(session, id, input.expectedVersion());
        if (row.knowledgeVersion() != null) {
            var knowledge = dao.candidateKnowledge(row.knowledgeVersion())
                    .orElseThrow(() -> new NotFoundException());
            var revision = revisions.revise(session, knowledge.knowledgeId(), knowledge.versionId());
            dao.promoteRevision(id, row.rowVersion(), revision.versionId());
            return new KnowledgeFollowUp.Promoted(null, revision.knowledgeId(), revision.versionId(), row.rowVersion() + 1);
        }
        if (!auth.hasRole(session, "DECIDE", row.department()) || !auth.hasRole(session, "CREATE", row.department())
                || input.issueId() == null || !auth.check(session, input.issueId(), "ISSUE", "DECIDE").allowed()) {
            throw new ForbiddenException();
        }
        if (dao.candidateIssues(id).stream().noneMatch(item -> item.id().equals(input.issueId()))) {
            throw new UnprocessableException();
        }
        dao.promote(id, row.rowVersion(), input.issueId());
        return new KnowledgeFollowUp.Promoted(input.issueId(), null, null, row.rowVersion() + 1);
    }

    @Override
    public CommandResult dismiss(SessionContext session, UUID id, KnowledgeFollowUp.Dismiss input) {
        var row = lockedCandidate(session, id, input.expectedVersion());
        if (!auth.hasRole(session, "DECIDE", row.department())) throw new ForbiddenException();
        dao.dismiss(id, row.rowVersion(), CommandRules.required(input.reason(), 2000));
        return new CommandResult(id, null, row.rowVersion() + 1);
    }

    @Override
    public List<KnowledgeFollowUp.ReviewDue> reviewDue(SessionContext session) {
        var department = department(session);
        if (department == null) return List.of();
        return dao.reviewDue(session.organizationId(), department).stream()
                .filter(item -> readable(session, item.versionId(), TYPE)).toList();
    }

    @Override
    public CommandResult completeReview(SessionContext session, UUID knowledge, UUID version,
                                        KnowledgeFollowUp.ReviewComplete input) {
        var row = commands.locked(session, CommandLock.WORK, () -> dao.lockReviewDue(session.organizationId(), knowledge,
                version).orElseThrow(NotFoundException::new), found -> {
            if (!readable(session, version, TYPE)) throw new NotFoundException();
            if (!auth.check(session, version, TYPE, "WRITE").allowed()) throw new ForbiddenException();
        }, found -> found.rowVersion(), input.expectedVersion());
        var now = OffsetDateTime.now();
        var next = input.nextReviewAt() == null ? now.plusDays(reviewDays) : input.nextReviewAt();
        if (!next.isAfter(now) || next.isAfter(now.plus(3 * 365, ChronoUnit.DAYS))) {
            throw new UnprocessableException();
        }
        this.knowledge.setReviewDue(version, row.rowVersion(), next);
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "KNOWLEDGE_REVIEWED",
                "KNOWLEDGE_VERSION", version).reason("REVIEW_COMPLETED").after("next_review_at", next));
        return new CommandResult(version, null, row.rowVersion() + 1);
    }

    /** Work lock, the candidate (visible and still open), then its version (CommandBlo.locked). */
    private KnowledgeFollowUpRow lockedCandidate(SessionContext session, UUID id, Long expectedVersion) {
        return commands.locked(session, CommandLock.WORK, () -> dao.lockCandidate(session.organizationId(), id)
                .orElseThrow(NotFoundException::new), row -> requireOpenCandidate(session, id, row),
                KnowledgeFollowUpRow::rowVersion, expectedVersion);
    }

    private void requireOpenCandidate(SessionContext session, UUID id, KnowledgeFollowUpRow row) {
        if (!row.department().equals(department(session))
                || dao.candidateIssues(id).stream().anyMatch(item -> !readable(session, item.id(), "ISSUE"))
                || (row.knowledgeVersion() != null && !readable(session, row.knowledgeVersion(), TYPE))) {
            throw new NotFoundException();
        }
        if (!"OPEN".equals(row.status())) throw new ConflictException();
    }

    private UUID department(SessionContext session) {
        return session.assignmentId() == null ? null
                : dao.assignmentDepartment(session.organizationId(), session.assignmentId()).orElse(null);
    }

    private boolean readable(SessionContext session, UUID id, String type) {
        var access = auth.checkRead(session, id, type);
        return access.allowed() && !access.emergency();
    }
}
