// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S073] 2026-12-28 AI 초안 원안: 모델 호출은 트랜잭션 밖, AI 원안과 사람 수정본 분리, 실패 시 재시도·틀 초안
package com.ekl.core.knowledge.blo;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import com.ekl.common.acl.service.PolicyGraphService;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.acl.service.PolicyRegistrationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao.ClosedCase;
import com.ekl.core.knowledge.dao.KnowledgeDraftDao;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.KnowledgeDraftPort;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Component
class IssueKnowledgeBloImpl implements IssueKnowledgeBlo {
    private static final Logger log = LoggerFactory.getLogger(IssueKnowledgeBloImpl.class);
    /** Model attempts before the template draft takes over (each attempt may also re-ask once inside the AI service). */
    static final int AI_ATTEMPTS = 3;
    private final LoginService login;
    private final AuthorizationService authorization;
    private final PolicyRegistrationService policies;
    private final CommandService commands;
    private final IssueKnowledgeDao cases;
    private final KnowledgeDraftDao drafts;
    private final PolicyGraphService graph;
    private final ObjectProvider<KnowledgeDraftPort> model;
    private final ClusterPermits permits;
    private final ClusterSettings settings;
    private final JsonMapper json;
    /** The AI draft prompt (ekl.knowledge-draft.prompt). Empty: the template draft only, as before. */
    private final String prompt;

    IssueKnowledgeBloImpl(LoginService login, AuthorizationService authorization, PolicyRegistrationService policies,
                         CommandService commands, IssueKnowledgeDao cases, KnowledgeDraftDao drafts,
                         PolicyGraphService graph, ObjectProvider<KnowledgeDraftPort> model, ClusterPermits permits,
                         ClusterSettings settings, JsonMapper json,
                         @Value("${ekl.knowledge-draft.prompt:}") String prompt) {
        this.graph = graph;
        this.model = model;
        this.permits = permits;
        this.settings = settings;
        this.json = json;
        this.prompt = prompt == null ? "" : prompt.strip();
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
                    return new CommandResult(draft(session, row, title, scope, null), null, 0L);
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
    public DraftWork prepareRequested(com.ekl.core.knowledge.RequestedDraft request) {
        var organization = cases.organization(request.issueId()).orElse(null);
        if (organization == null) {
            cases.finishRequested(request.event());
            return null;
        }
        commands.lockWork(organization);
        var row = cases.lock(organization, request.issueId()).orElse(null);
        if (row == null || cases.draft(row.id()).isPresent()) {
            cases.finishRequested(request.event());
            return null;
        }
        var session = drafter(organization, row);
        var title = defaultTitle(row);
        if (prompt.isEmpty() || model.getIfAvailable() == null) {
            draft(session, row, title, row.applicability(), null);
            cases.finishRequested(request.event());
            return null;
        }
        requireDraftable(row);
        var record = cases.material(row.id(), row.decision());
        boolean noAction = "NO_REPLY_NEEDED".equals(row.closeType());
        var material = new KnowledgeDraftPort.Material(title, text(record.vocTitle(), 300), text(record.voc(), 8000),
                text(record.decision(), 4000), text(record.reason(), 4000),
                text(noAction ? row.note() : row.summary(), 8000), text(row.applicability(), 2000),
                text(row.limitations(), 2000));
        if (material.outcome().isBlank()) {
            draft(session, row, title, row.applicability(), null);
            cases.finishRequested(request.event());
            return null;
        }
        return new DraftWork(request, organization, row.id(), row.revision(), prompt, material);
    }

    @Override
    public DraftOutcome generate(DraftWork work) {
        var port = model.getIfAvailable();
        if (port == null) return new DraftOutcome(null, "AI_DISABLED", false);
        // The draft runs on the generation model, so it takes one of the generation slots counted across servers.
        ClusterPermits.Permit permit;
        try {
            permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
        } catch (ClusterBusyException busy) {
            return new DraftOutcome(null, "GENERATION_BUSY", true);
        }
        try (permit) {
            return new DraftOutcome(port.draft(work.prompt(), work.material()), null, false);
        } catch (AiCallFailure failure) {
            return new DraftOutcome(null, failure.getMessage(), failure.retryable());
        } catch (RuntimeException failure) {
            log.warn("knowledge draft call failed issue={} reason={}", work.issue(), failure.getMessage());
            return new DraftOutcome(null, "AI_CALL_FAILED", true);
        }
    }

    /**
     * The issue is locked again and checked: a draft made meanwhile (a person asked for one) wins, and an issue whose
     * record changed while the model wrote is drafted again from the new record. The AI original goes into
     * ai_analyses unchanged; the draft version is a copy a person edits. After the last model attempt the template
     * draft is made, with the failure recorded, so a person writes it (T144).
     */
    @Override
    public void completeRequested(DraftWork work, DraftOutcome outcome) {
        var request = work.request();
        if (!cases.lockLease(request)) return;
        commands.lockWork(work.organization());
        var row = cases.lock(work.organization(), work.issue()).orElse(null);
        if (row == null || cases.draft(row.id()).isPresent()) {
            cases.finishRequested(request.event());
            return;
        }
        if (row.revision() != work.revision()) {
            cases.failRequested(request.event(), "ISSUE_CHANGED");
            return;
        }
        var session = drafter(work.organization(), row);
        var ai = outcome.draft();
        if (ai != null) {
            var sections = ai.sections();
            var output = new LinkedHashMap<String, Object>();
            output.put("mode", ai.mode());
            output.put("model", ai.model());
            output.put("title", ai.title());
            output.put("sections", sections);
            var body = aiBody(row, sections);
            output.put("body", body);
            output.put("flags", ai.flags());
            output.put("issue_revision", row.revision());
            var analysis = cases.analysis(row.id(), request.event(), "SUCCEEDED", json.writeValueAsString(output),
                    ai.model(), work.prompt(), null);
            draft(session, row, ai.title(), row.applicability(), new Origin("AI", analysis, body));
            cases.finishRequested(request.event());
            return;
        }
        if (outcome.retryable() && request.attempts() < AI_ATTEMPTS) {
            cases.failRequested(request.event(), outcome.error());
            return;
        }
        var analysis = cases.analysis(row.id(), request.event(), "FAILED", null, null, work.prompt(), outcome.error());
        draft(session, row, defaultTitle(row), row.applicability(), new Origin("TEMPLATE", analysis, null));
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

    /** How a draft came to be: AI (body is the AI original as Core assembled it) or TEMPLATE after an AI failure. */
    private record Origin(String draftedBy, UUID analysis, String body) {}

    /** The handler at close time writes the draft, so the usual drafter rules and independent approval still apply. */
    private SessionContext drafter(UUID organization, ClosedCase row) {
        var session = cases.handlerSession(organization, row.department(), row.handler())
                .orElseThrow(() -> new IllegalStateException("HANDLER_UNAVAILABLE"));
        var access = authorization.checkRead(session, row.id(), "ISSUE");
        if (!access.allowed() || access.emergency() || !mayDraft(session, row)) throw new IllegalStateException("HANDLER_NOT_AUTHORIZED");
        return session;
    }

    private static String defaultTitle(ClosedCase row) {
        var title = row.title() == null || row.title().isBlank() ? "Case 처리 지식" : row.title().strip();
        return title.length() > 255 ? title.substring(0, 255) : title;
    }

    private static String text(String value, int limit) {
        if (value == null) return "";
        var stripped = value.strip();
        return stripped.length() <= limit ? stripped : stripped.substring(0, limit);
    }

    private static void requireDraftable(ClosedCase row) {
        if (!"CLOSED".equals(row.state()) || row.classification() == null || row.decision() == null
                || (row.outcome() == null && !"NO_REPLY_NEEDED".equals(row.closeType()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    /**
     * The draft body from the model's sections, in fixed order. Conditions and limitations the record never had are not
     * taken from the model; a closing without action and without conditions keeps the placeholder the submit check
     * looks for, so a person writes them.
     */
    private static String aiBody(ClosedCase row, KnowledgeDraftPort.Sections sections) {
        boolean noAction = "NO_REPLY_NEEDED".equals(row.closeType());
        // Sections the record has no material for are not taken from the model (the AI service drops them too).
        var conditions = blank(row.applicability()) ? noAction ? IssueKnowledge.PLACEHOLDER : null
                : blank(sections.conditions()) ? row.applicability() : sections.conditions().strip();
        var body = new StringBuilder();
        append(body, "문제 상황", sections.problem());
        append(body, "처리 결과", sections.solution());
        append(body, "적용 조건", conditions);
        append(body, "한계", blank(row.limitations()) ? null : sections.limitations());
        return body.toString();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static void append(StringBuilder body, String heading, String text) {
        if (blank(text)) return;
        if (!body.isEmpty()) body.append("\n\n");
        body.append("## ").append(heading).append('\n').append(text.strip());
    }

    private UUID draft(SessionContext session, ClosedCase row, String title, String scope, Origin origin) {
        requireDraftable(row);
        boolean noAction = "NO_REPLY_NEEDED".equals(row.closeType());
        var summary = noAction ? row.note() : row.summary();
        var knowledge = UUID.randomUUID();
        var version = UUID.randomUUID();
        var outcome = row.outcome() == null ? cases.outcome(row, scope) : row.outcome();
        if (noAction && scope != null) cases.requireApplicability(outcome, scope);
        var conditions = scope != null ? scope : noAction ? IssueKnowledge.PLACEHOLDER : null;
        var source = new NewKnowledge.Source("PRIMARY", null, row.id(), outcome, "종결 결과");
        var body = origin != null && origin.body() != null ? origin.body()
                : "## 처리 결과\n" + summary + (conditions == null ? "" : "\n\n## 적용 조건\n" + conditions)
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
        if (origin == null) cases.register(row.id(), version);
        else cases.register(row.id(), version, origin.draftedBy(), origin.analysis());
        cases.requested(row.id(), session.accountId());
        return knowledge;
    }
}
