// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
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
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.core.knowledge.dao.KnowledgeFollowUpDao;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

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
        commands.lockWork(session.organizationId());
        var row = visibleCandidate(session, id);
        CommandRules.requireVersion(row.rowVersion(), input.expectedVersion());
        if (row.knowledgeVersion() != null) {
            var knowledge = dao.candidateKnowledge(row.knowledgeVersion())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var revision = revisions.revise(session, knowledge.knowledgeId(), knowledge.versionId());
            dao.promoteRevision(id, row.rowVersion(), revision.versionId());
            return new KnowledgeFollowUp.Promoted(null, revision.knowledgeId(), revision.versionId(), row.rowVersion() + 1);
        }
        if (!auth.hasRole(session, "DECIDE", row.department()) || !auth.hasRole(session, "CREATE", row.department())
                || input.issueId() == null || !auth.check(session, input.issueId(), "ISSUE", "DECIDE").allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (dao.candidateIssues(id).stream().noneMatch(item -> item.id().equals(input.issueId()))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        dao.promote(id, row.rowVersion(), input.issueId());
        return new KnowledgeFollowUp.Promoted(input.issueId(), null, null, row.rowVersion() + 1);
    }

    @Override
    public CommandResult dismiss(SessionContext session, UUID id, KnowledgeFollowUp.Dismiss input) {
        commands.lockWork(session.organizationId());
        var row = visibleCandidate(session, id);
        CommandRules.requireVersion(row.rowVersion(), input.expectedVersion());
        if (!auth.hasRole(session, "DECIDE", row.department())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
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
        commands.lockWork(session.organizationId());
        var row = dao.lockReviewDue(session.organizationId(), knowledge, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!readable(session, version, TYPE)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!auth.check(session, version, TYPE, "WRITE").allowed()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        CommandRules.requireVersion(row.rowVersion(), input.expectedVersion());
        var now = OffsetDateTime.now();
        var next = input.nextReviewAt() == null ? now.plusDays(reviewDays) : input.nextReviewAt();
        if (!next.isAfter(now) || next.isAfter(now.plus(3 * 365, ChronoUnit.DAYS))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        this.knowledge.setReviewDue(version, row.rowVersion(), next);
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "KNOWLEDGE_REVIEWED",
                "KNOWLEDGE_VERSION", version).reason("REVIEW_COMPLETED").after("next_review_at", next));
        return new CommandResult(version, null, row.rowVersion() + 1);
    }

    private KnowledgeFollowUpRow visibleCandidate(SessionContext session, UUID id) {
        var row = dao.lockCandidate(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!row.department().equals(department(session))
                || dao.candidateIssues(id).stream().anyMatch(item -> !readable(session, item.id(), "ISSUE"))
                || (row.knowledgeVersion() != null && !readable(session, row.knowledgeVersion(), TYPE))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!"OPEN".equals(row.status())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return row;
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
