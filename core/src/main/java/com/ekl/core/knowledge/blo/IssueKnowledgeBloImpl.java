// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.core.knowledge.blo;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import com.ekl.common.acl.service.PolicyGraphService;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.acl.service.PolicyRegistrationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.CommandResult;
import com.ekl.common.support.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao.ClosedCase;
import com.ekl.core.knowledge.dao.KnowledgeDraftDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class IssueKnowledgeBloImpl implements IssueKnowledgeBlo {
    private final LoginService login;
    private final AuthorizationService authorization;
    private final PolicyRegistrationService policies;
    private final CommandService commands;
    private final IssueKnowledgeDao cases;
    private final KnowledgeDraftDao drafts;
    private final PolicyGraphService graph;

    IssueKnowledgeBloImpl(LoginService login, AuthorizationService authorization, PolicyRegistrationService policies,
                         CommandService commands, IssueKnowledgeDao cases, KnowledgeDraftDao drafts,
                         PolicyGraphService graph) {
        this.graph = graph;
        this.login = login;
        this.authorization = authorization;
        this.policies = policies;
        this.commands = commands;
        this.cases = cases;
        this.drafts = drafts;
    }

    @Override
    public NewKnowledge.Created create(RequestActor actor, UUID id, String key, IssueKnowledge input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var row = cases.lock(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var access = authorization.checkRead(session, id, "ISSUE");
        if (!access.allowed() || access.emergency()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!mayDraft(session, row)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var title = CommandRules.required(input.title(), 255);
        var applicability = input.applicability() == null ? null : CommandRules.required(input.applicability(), 2000);
        var result = commands.once(session, "POST /issues/" + id + "/knowledge-drafts", key,
                CommandRules.digest(title, applicability, input.expectedVersion()), 201, () -> {
                    var existing = cases.draft(id);
                    if (existing.isPresent()) {
                        // Asking again after a rejection turns the knowledge setting back on (design 6.3.3).
                        cases.requested(id, session.accountId());
                        return new CommandResult(existing.get().knowledgeId(), null, 0L);
                    }
                    CommandRules.requireVersion(row.revision(), input.expectedVersion());
                    var scope = row.applicability() == null ? applicability : row.applicability();
                    if ("NO_REPLY_NEEDED".equals(row.closeType())) scope = CommandRules.required(scope, 2000);
                    return new CommandResult(draft(session, row, title, scope), null, 0L);
                });
        return new NewKnowledge.Created(result.id(), drafts.initialVersion(result.id()));
    }

    /**
     * Creates the draft requested by the AI knowledge setting when the Case closed (design 3.3.5). The author is the
     * Case handler at close time, so the usual drafter rules and independent approval still apply.
     */
    @Override
    public java.util.Optional<com.ekl.core.knowledge.RequestedDraft> nextRequested() {
        return cases.claimRequested();
    }

    @Override
    public void draftRequested(com.ekl.core.knowledge.RequestedDraft request) {
        var organization = cases.organization(request.issueId()).orElse(null);
        if (organization == null) {
            cases.finishRequested(request.event());
            return;
        }
        commands.lockWork(organization);
        var row = cases.lock(organization, request.issueId()).orElse(null);
        if (row == null || cases.draft(row.id()).isPresent()) {
            cases.finishRequested(request.event());
            return;
        }
        var session = cases.handlerSession(organization, row.department(), row.handler())
                .orElseThrow(() -> new IllegalStateException("HANDLER_UNAVAILABLE"));
        var access = authorization.checkRead(session, row.id(), "ISSUE");
        if (!access.allowed() || access.emergency() || !mayDraft(session, row)) throw new IllegalStateException("HANDLER_NOT_AUTHORIZED");
        var title = row.title() == null || row.title().isBlank() ? "Case 처리 지식" : row.title().strip();
        draft(session, row, title.length() > 255 ? title.substring(0, 255) : title, row.applicability());
        cases.finishRequested(request.event());
    }

    @Override
    public void failRequested(UUID event, String code) {
        cases.failRequested(event, code);
    }

    private boolean mayDraft(SessionContext session, ClosedCase row) {
        return session.accountId().equals(row.handler()) && authorization.hasRole(session, "CREATE", row.department())
                && authorization.check(session, row.id(), "ISSUE", "DECIDE").allowed();
    }

    private UUID draft(SessionContext session, ClosedCase row, String title, String scope) {
        if (!"CLOSED".equals(row.state()) || row.classification() == null || row.decision() == null
                || (row.outcome() == null && !"NO_REPLY_NEEDED".equals(row.closeType()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        boolean noAction = "NO_REPLY_NEEDED".equals(row.closeType());
        var summary = noAction ? row.note() : row.summary();
        var knowledge = UUID.randomUUID();
        var version = UUID.randomUUID();
        var outcome = row.outcome() == null ? cases.outcome(row, scope) : row.outcome();
        if (noAction && scope != null) cases.requireApplicability(outcome, scope);
        var conditions = scope != null ? scope : noAction ? IssueKnowledge.PLACEHOLDER : null;
        var source = new NewKnowledge.Source("PRIMARY", null, row.id(), outcome, "종결 결과");
        var body = "## 처리 결과\n" + summary + (conditions == null ? "" : "\n\n## 적용 조건\n" + conditions)
                + (row.limitations() == null ? "" : "\n\n## 한계\n" + row.limitations());
        policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), version,
                "KNOWLEDGE_VERSION", row.department(), row.classification(), null));
        drafts.insert(session, knowledge, version, new NewKnowledge(title,
                noAction ? "REFERENCE" : "FAIL".equals(row.result()) ? "LESSON" : "SOLUTION", body,
                List.of(source), row.classification(), null, null),
                LocalBlobStore.sha256(body.getBytes(StandardCharsets.UTF_8)));
        drafts.addSource(version, source, new KnowledgeDraftDao.SourcePolicy(row.id(), "ISSUE", row.department(),
                row.classification()));
        graph.dependenciesChanged(List.of(version));
        cases.register(row.id(), version);
        cases.requested(row.id(), session.accountId());
        return knowledge;
    }
}
