// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S008] 2026-11-29 합의 부서 열람자가 없는 지식 상신 차단
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S016] 2026-11-29 승인 대상에 실제 배포 대상 해시 포함
// [S018] 2026-11-29 지식 상신 회수
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.blo;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.core.issue.dao.IssueDao;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.distribution.blo.DistributionCommandBlo;
import com.ekl.core.knowledge.KnowledgeReview;
import com.ekl.core.knowledge.dao.KnowledgeReviewDao;
import com.ekl.core.knowledge.dao.KnowledgeWorkspaceDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class KnowledgeReviewBloImpl implements KnowledgeReviewBlo {
    private static final String TYPE = "KNOWLEDGE_VERSION";
    private static final Set<String> DECISIONS = Set.of("APPROVE", "RETURN", "REJECT");
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final DistributionCommandBlo distribution;
    private final KnowledgeReviewDao dao;
    private final KnowledgeDao knowledge;
    private final IssueDao issues;
    private final AuditDao audit;
    private final KnowledgeWorkspaceDao workspace;

    KnowledgeReviewBloImpl(AuthorizationBlo auth, CommandBlo commands, DistributionCommandBlo distribution,
                          KnowledgeReviewDao dao, KnowledgeDao knowledge, IssueDao issues, AuditDao audit,
                          KnowledgeWorkspaceDao workspace) {
        this.knowledge = knowledge;
        this.issues = issues;
        this.audit = audit;
        this.auth = auth;
        this.commands = commands;
        this.distribution = distribution;
        this.dao = dao;
        this.workspace = workspace;
    }

    @Override
    public UUID submit(SessionContext session, UUID knowledge, UUID version, KnowledgeReview.Submit input) {
        var row = dao.lockVersion(session.organizationId(), knowledge, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireRead(session, version, TYPE);
        if (!session.accountId().equals(row.author()) || !auth.hasRole(session, "SUBMIT", row.department())
                || !auth.check(session, version, TYPE, "SUBMIT").allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        CommandRules.requireVersion(row.revision(), input.expectedVersion());
        if (!"DRAFT".equals(row.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var reason = CommandRules.required(input.reason(), 2000);
        if (dao.hasPlaceholder(version, com.ekl.core.knowledge.IssueKnowledge.PLACEHOLDER)) {
            var failure = new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            failure.getBody().setProperty("code", "DRAFT_PLACEHOLDER");
            throw failure;
        }
        if (dao.issueKnowledgeOff(version)) {
            var failure = new ResponseStatusException(HttpStatus.CONFLICT);
            failure.getBody().setProperty("code", "KNOWLEDGE_REJECTED");
            throw failure;
        }
        var adds = adjustments(input.adds(), row.department());
        var excludes = adjustments(input.excludes(), row.department());
        if (adds.stream().anyMatch(add -> excludes.stream().anyMatch(exclude -> exclude.department().equals(add.department())))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var sources = sourceHash(session, version);
        distribution.planAutomatic(session, version, row.department(), reason);
        var step = dao.submit(session.organizationId(), row, session.accountId(), sources, targetHash(row), adds, excludes);
        this.knowledge.markInReview(row.id(), session.accountId());
        requireAgreementReaders(session, step, version);
        return step;
    }

    private List<KnowledgeReview.Adjustment> adjustments(List<KnowledgeReview.Adjustment> input, UUID owner) {
        if (input.size() > 10) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        var seen = new java.util.HashSet<UUID>();
        return input.stream().map(item -> {
            if (item == null || item.department() == null || item.department().equals(owner) || !seen.add(item.department())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            return new KnowledgeReview.Adjustment(item.department(), CommandRules.required(item.reason(), 2000));
        }).toList();
    }

    @Override
    public KnowledgeReview.LinePreview linePreview(SessionContext session, UUID knowledge, UUID version) {
        var row = dao.lockVersion(session.organizationId(), knowledge, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireRead(session, version, TYPE);
        if (!session.accountId().equals(row.author())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var departments = dao.activeDepartments(session.organizationId());
        var owner = departments.stream().filter(item -> item.id().equals(row.department())).findFirst()
                .orElse(new KnowledgeReview.LineDepartment(row.department(), null));
        return new KnowledgeReview.LinePreview(dao.automaticAgreements(version), owner,
                departments.stream().filter(item -> !item.id().equals(row.department())).toList());
    }

    /**
     * Every agreement department needs at least one independent approver who can already read the version and its
     * sources. Agreement never widens access, so a line without such a reader could never be decided.
     */
    private void requireAgreementReaders(SessionContext session, UUID finalStep, UUID version) {
        for (var department : dao.agreementDepartments(finalStep)) {
            boolean reader = dao.approvers(session.organizationId(), department, session.accountId()).stream()
                    .anyMatch(approver -> {
                        var access = auth.checkRead(approver, version, TYPE);
                        return access.allowed() && !access.emergency();
                    });
            if (!reader) {
                var failure = new ResponseStatusException(HttpStatus.CONFLICT);
                failure.getBody().setProperty("code", "AGREEMENT_READER_REQUIRED");
                failure.getBody().setProperty("department_id", department.toString());
                throw failure;
            }
        }
    }

    /**
     * The drafter withdraws a submission that has no final decision yet (design S04 [회수]). The line closes as
     * WITHDRAWN, open steps are cancelled, the planned distribution is cancelled and the version returns to DRAFT.
     */
    @Override
    public long withdraw(SessionContext session, UUID knowledge, UUID version, KnowledgeReview.Submit input) {
        var row = dao.lockVersion(session.organizationId(), knowledge, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireRead(session, version, TYPE);
        if (!session.accountId().equals(row.author())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        CommandRules.requireVersion(row.revision(), input.expectedVersion());
        var reason = CommandRules.required(input.reason(), 2000);
        var line = dao.openLine(version).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        if (!"REVIEW".equals(row.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        dao.withdraw(row, line, session.accountId(), reason);
        this.knowledge.returnToDraft(row.id());
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "KNOWLEDGE_WITHDRAW",
                "KNOWLEDGE_VERSION", row.id()).reason("WITHDRAWN").after("reason", reason));
        distribution.withdrawVersion(session, version);
        return row.revision() + 1;
    }

    @Override
    public CommandResult decide(SessionContext session, UUID id, String key, KnowledgeReview.Decision input) {
        if (input.decision() == null || !DECISIONS.contains(input.decision())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var reason = "APPROVE".equals(input.decision()) && input.reason() == null
                ? null : CommandRules.required(input.reason(), 2000);
        var step = dao.step(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var row = dao.lockVersion(session.organizationId(), step.knowledge(), step.version())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireRead(session, row.id(), TYPE);
        if (!canDecide(session, step)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        boolean approval = "APPROVE".equals(input.decision());
        boolean publish = approval && "FINAL".equals(step.kind());
        if (publish && (!auth.check(session, row.id(), TYPE, "PUBLISH").allowed()
                || !auth.check(session, row.id(), TYPE, "DISTRIBUTE").allowed())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return commands.once(session, "POST /approval-steps/" + id + "/decision", key,
                CommandRules.digest(input.decision(), reason, input.expectedVersion()), publish ? 202 : 200, () -> {
                    CommandRules.requireVersion(step.revision(), input.expectedVersion());
                    if (!"OPEN".equals(step.state()) || !"REVIEW".equals(row.state())
                            || ("FINAL".equals(step.kind()) && !dao.earlierStepsDone(step.line()))
                            || dao.decidedByPerson(step.line(), session.accountId())
                            || !dao.stepForVersion(session.organizationId(), row.id(), session.assignmentId()).orElseThrow().id().equals(id)) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT);
                    }
                    if (publish && !dao.matchesSubmission(row, sourceHash(session, row.id()), targetHash(row))) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT);
                    }
                    if (approval && !publish) {
                        if (!dao.matchesSubmission(row, sourceHash(session, row.id()), targetHash(row))) {
                            throw new ResponseStatusException(HttpStatus.CONFLICT);
                        }
                        dao.agree(step, session.accountId(), reason);
                        return new CommandResult(row.id(), null, row.revision());
                    }
                    if (publish) issues.verifyOutcome(row.id(), session.accountId());
                    dao.recordDecision(row, step, session.accountId(), input.decision(), reason);
                    if ("APPROVE".equals(input.decision())) this.knowledge.publish(row.id());
                    else this.knowledge.returnToDraft(row.id());
                    UUID index = null;
                    if (publish) {
                        index = commands.enqueue(TYPE, row.id(), row.revision() + 1, "KnowledgeIndexRequested",
                                session.accountId(), row.id());
                        distribution.queueAutomatic(session, row.id());
                        // A newly published version changes what queries may cite (review P3-2).
                        commands.bumpPolicyEpoch(session.organizationId());
                    } else {
                        distribution.withdrawVersion(session, row.id());
                        if ("REJECT".equals(input.decision())) {
                            for (var issue : issues.clearKnowledgeRequests(row.id())) {
                                audit.record(AuditEvent.allow(session.organizationId(), session.accountId(),
                                        "ISSUE_KNOWLEDGE_REJECTED", "ISSUE", issue).reason("KNOWLEDGE_REJECTED")
                                        .after("version_id", row.id()));
                            }
                        }
                    }
                    return new CommandResult(row.id(), index, row.revision() + 1);
                });
    }

    @Override
    public KnowledgeReview.Step step(SessionContext session, UUID version) {
        return dao.stepForVersion(session.organizationId(), version, session.assignmentId()).map(step -> new KnowledgeReview.Step(
                step.id(), step.state(), step.revision(), "OPEN".equals(step.state()) && canDecide(session, step),
                step.drafter().equals(session.accountId()) ? step.reason() : null, step.kind())).orElse(null);
    }

    private boolean canDecide(SessionContext session, KnowledgeReview.Pending step) {
        return !session.accountId().equals(step.drafter()) && !dao.samePerson(session.accountId(), step.drafter())
                && auth.hasRole(session, "APPROVE", step.department())
                && ("AGREE".equals(step.kind()) || auth.check(session, step.version(), TYPE, "APPROVE").allowed());
    }

    private byte[] sourceHash(SessionContext session, UUID version) {
        var sources = workspace.liveSources(version);
        if (sources.isEmpty() || sources.size() != workspace.sourceCount(version)
                || sources.stream().anyMatch(source -> !source.current())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        sources.forEach(source -> {
            if (source.documentId() != null) requireRead(session, source.documentId(), "DOCUMENT");
            else requireRead(session, source.issueId(), "ISSUE");
        });
        var documents = dao.documentSourceHash(version);
        return sources.stream().allMatch(source -> source.issueId() == null) ? documents
                : CommandRules.digest(documents, dao.caseSourceHash(version));
    }

    /** Design 6.3.1: the planned distribution targets are part of what the approver approves. */
    private byte[] targetHash(KnowledgeReview.Version row) {
        return CommandRules.digest("READABLE_ONLY", row.department(), dao.plannedTargetsHash(row.id()));
    }

    private void requireRead(SessionContext session, UUID id, String type) {
        var access = auth.checkRead(session, id, type);
        if (!access.allowed() || access.emergency()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
