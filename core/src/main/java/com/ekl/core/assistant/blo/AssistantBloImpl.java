// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 도구는 실행자 본인 세션 권한으로, 제안은 승인 후 기존 업무 API로
// [S083] 2026-12-30 관계 따라가기 도구(follow_relation, 설정값): 검색 결과에서 지식그래프로 이어진 자료를 담당자 권한으로
// [S090] 2026-12-30 도구 한 단계(AssistantToolStep)·실행 기록 보기(AssistantHistory)·글 자르기(AssistantText)를 나눔(동작 같음)
// [S090] 2026-12-30 다른 영역(이슈·검색) 호출은 Service가 조합: 도구는 Tools로 받고, 승인은 Service가 이슈 BLO로 실행
package com.ekl.core.assistant.blo;

import com.ekl.core.assistant.StepRow;
import com.ekl.core.assistant.ProposalRow;
import com.ekl.core.assistant.AssistantUsed;
import com.ekl.core.assistant.AssistantAsked;
import com.ekl.core.assistant.AssistantRejection;
import com.ekl.core.assistant.AssistantApproval;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandRules;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.AssistantPort;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.dao.AssistantDao;
import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.retrieval.OutputGuard;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static com.ekl.core.assistant.blo.AssistantText.*;

@Component
class AssistantBloImpl implements AssistantBlo {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AssistantBloImpl.class);

    private final AuditDao auditEvents;
    private final AuthorizationBlo authorization;
    private final AssistantDao dao;
    private final AssistantHistory history;
    private final ObjectProvider<AssistantPort> model;
    private final JsonMapper json;
    private final String prompt;
    private final Duration deadline;
    private final boolean followRelation;

    AssistantBloImpl(AuthorizationBlo authorization, AssistantDao dao, AssistantHistory history,
                     ObjectProvider<AssistantPort> model,
                     JsonMapper json,
                     @Value("${ekl.assistant.prompt:voc-assistant-v2}") String prompt,
                     @Value("${ekl.assistant.deadline:120s}") Duration deadline,
                     @Value("${ekl.assistant.follow-relation:false}") boolean followRelation, AuditDao auditEvents) {
        this.auditEvents = auditEvents;
        this.followRelation = followRelation;
        this.authorization = authorization;
        this.dao = dao;
        this.history = history;
        this.model = model;
        this.json = json;
        this.prompt = prompt;
        this.deadline = deadline;
    }

    @Override
    public AssistantRunProgress begin(RequestActor actor, SessionContext session, UUID issueId, java.util.Optional<IssueWorkspace.Detail> found) {
        // The runner must be able to read the issue now (no emergency access) and act on it in some way; the tools
        // and proposal kinds follow what the existing screens already allow this person.
        var detail = found.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if ("CLOSED".equals(detail.issue().state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var run = new AssistantRunProgress();
        if (detail.canDecide()) {
            run.kinds.add("DECISION");
            if (!detail.knowledgeRequested()) run.kinds.add("KNOWLEDGE");
        }
        if (detail.canTriage()) run.kinds.add("TRIAGE");
        if (run.kinds.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var text = detail.cleanText() == null ? "" : detail.cleanText().strip();
        if (text.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        run.actor = actor;
        run.session = session;
        run.epoch = dao.policyEpoch(session.organizationId());
        run.issueId = issueId;
        run.issueVersion = detail.rowVersion();
        run.title = cut(detail.issue().title(), 300);
        run.text = cut(text, 8000);
        run.prompt = prompt;
        run.tools.addAll(List.of("search", "similar_issues", "open_issue"));
        // [S083] Following the knowledge graph from a search result, offered only when turned on (measured first).
        if (followRelation) run.tools.add("follow_relation");
        if (run.kinds.contains("TRIAGE")) {
            var departments = dao.departments(session.organizationId(), 80);
            for (int i = 0; i < departments.size(); i++) {
                var department = departments.get(i);
                var candidate = TriagePort.Candidate.department(i + 1, department.name(), department.duty());
                run.departmentKeys.add(candidate);
                run.departments.put(candidate.key(), new AssistantCandidateDepartment(department.id(), department.name()));
            }
            if (run.departments.isEmpty()) run.kinds.remove("TRIAGE");
        }
        var current = new LinkedHashMap<String, Object>();
        current.put("type", detail.type());
        current.put("urgency", detail.urgency());
        current.put("department", detail.department());
        current.put("decision", detail.decision() == null ? null : detail.decision().description());
        current.put("decision_reason", detail.decision() == null ? null : detail.decision().reason());
        current.put("knowledge_requested", detail.knowledgeRequested());
        run.current = current;
        dao.abandonStale(issueId, session.accountId(), deadline.multipliedBy(2));
        if (!dao.start(run.id, session, issueId, run.epoch, run.issueVersion, prompt)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return run;
    }

    @Override
    public String unchanged(AssistantRunProgress run, SessionCheck current) {
        if (System.nanoTime() - run.started > deadline.toNanos()) return "TIMEOUT";
        try {
            // A changed assignment (concurrent jobs), a revoked session or a permission change anywhere in the
            // organization stops the run: the tools would otherwise keep reading with what the run started with.
            if (!current.current().equals(run.session)) return "SESSION_CHANGED";
        } catch (RuntimeException expired) {
            return "SESSION_CHANGED";
        }
        return dao.policyEpoch(run.session.organizationId()) == run.epoch ? null : "POLICY_CHANGED";
    }

    @Override
    public AssistantAsked ask(AssistantRunProgress run) {
        var port = model.getIfAvailable();
        long started = System.nanoTime();
        if (port == null) return new AssistantAsked(null, "AI_UNAVAILABLE", 0);
        try {
            var step = port.step(run.prompt, new AssistantPort.Material(run.title, run.text, List.copyOf(run.tools),
                    List.copyOf(run.kinds), List.copyOf(run.departmentKeys), List.copyOf(run.history),
                    MAX_STEPS - run.steps));
            run.model = step.model();
            return new AssistantAsked(step, null, millis(started));
        } catch (AiCallFailure failure) {
            return new AssistantAsked(null, failure.getMessage(), millis(started));
        }
    }

    @Override
    public boolean repeats(AssistantRunProgress run, AssistantPort.Step step) {
        return run.history.stream().anyMatch(done -> done.tool().equals(step.tool())
                && Objects.equals(done.argument(), step.argument()));
    }

    @Override
    public AssistantUsed use(AssistantRunProgress run, AssistantPort.Step step, AssistantTools tools) {
        return AssistantToolStep.use(run, step, tools);
    }

    @Override
    public Assistant.Runs runs(SessionContext session, UUID issueId, boolean enabled) {
        return history.runs(session, issueId, enabled);
    }

    @Override
    public void record(AssistantRunProgress run, String kind, String tool, String argument, String outcome,
                       List<Assistant.Result> results, List<String> flags, int latencyMs) {
        run.steps++;
        dao.addStep(run.id, new StepRow(run.steps, kind, tool, argument, outcome, json.writeValueAsString(
                results.stream().map(result -> {
                    var stored = new LinkedHashMap<String, Object>();
                    stored.put("key", result.key());
                    stored.put("kind", result.kind());
                    stored.put("id", result.id());
                    stored.put("title", result.title());
                    return stored;
                }).toList()), flags == null ? List.of() : flags, latencyMs));
    }

    @Override
    public void conclude(AssistantRunProgress run, String state, String stopReason, AssistantPort.Proposal proposal) {
        String finalState = state;
        String reason = stopReason;
        UUID proposalId = null;
        String kind = null;
        if ("PROPOSED".equals(state)) {
            var checked = check(run, proposal);
            if (checked == null) {
                if (proposal != null && proposal.kind() != null) {
                    // Which check refused it, never the text itself.
                    log.warn("assistant proposal refused run={} kind={} allowed={} reason={} evidence={} blocked={}",
                            run.id, proposal.kind(), run.kinds.contains(proposal.kind()),
                            proposal.reason() != null && !proposal.reason().isBlank(),
                            proposal.evidence() != null && run.keys.keySet().containsAll(proposal.evidence()),
                            OutputGuard.blocks(String.valueOf(proposal.reason()))
                                    || OutputGuard.blocks(String.valueOf(proposal.decision())));
                }
                finalState = proposal == null || proposal.kind() == null ? "NO_PROPOSAL" : "STOPPED";
                reason = "NO_PROPOSAL".equals(finalState) ? null : "INVALID_PROPOSAL";
            } else {
                proposalId = UUID.randomUUID();
                kind = proposal.kind();
                dao.addProposal(proposalId, run.id, run.session, run.issueId, kind, json.writeValueAsString(checked.get(0)),
                        json.writeValueAsString(checked.get(1)), cut(proposal.reason().strip(), 500),
                        json.writeValueAsString(proposal.evidence().stream().distinct().toList()), run.issueVersion);
            }
        }
        dao.finish(run.id, finalState, reason, run.steps, run.model);
        var meta = new LinkedHashMap<String, Object>();
        meta.put("run_id", run.id);
        meta.put("steps", run.steps);
        meta.put("stop_reason", reason);
        meta.put("proposal_id", proposalId);
        meta.put("proposal_kind", kind);
        meta.put("prompt", run.prompt);
        meta.put("policy_epoch", run.epoch);
        audit(run.session, "ASSISTANT_RUN", "ISSUE", run.issueId, finalState, null, json.writeValueAsString(meta));
    }

    /** before and after of a proposal Core accepts, or null when it names a kind, key or value this run never gave. */
    private List<Map<String, Object>> check(AssistantRunProgress run, AssistantPort.Proposal proposal) {
        if (proposal == null || proposal.kind() == null || !run.kinds.contains(proposal.kind())
                || proposal.reason() == null || proposal.reason().isBlank() || proposal.evidence() == null
                || !run.keys.keySet().containsAll(proposal.evidence())
                || OutputGuard.blocks(proposal.reason())) {
            return null;
        }
        var before = new LinkedHashMap<String, Object>();
        var after = new LinkedHashMap<String, Object>();
        switch (proposal.kind()) {
            case "DECISION" -> {
                var decision = proposal.decision() == null ? "" : proposal.decision().strip();
                if (decision.isEmpty() || decision.length() > 2000 || OutputGuard.blocks(decision)) return null;
                before.put("decision", run.current.get("decision"));
                before.put("reason", run.current.get("decision_reason"));
                after.put("decision", decision);
                after.put("reason", cut(proposal.reason().strip(), 500));
            }
            case "KNOWLEDGE" -> {
                before.put("knowledge_requested", run.current.get("knowledge_requested"));
                after.put("knowledge_requested", true);
            }
            case "TRIAGE" -> {
                var department = run.departments.get(proposal.department());
                if (department == null || proposal.type() == null || proposal.urgency() == null) return null;
                before.put("type", run.current.get("type"));
                before.put("urgency", run.current.get("urgency"));
                before.put("department", run.current.get("department"));
                after.put("type", proposal.type());
                after.put("urgency", proposal.urgency());
                after.put("department", department.name());
                after.put("department_id", department.id());
            }
            default -> {
                return null;
            }
        }
        return List.of(before, after);
    }

    @Override
    public AssistantApproval approval(SessionContext session, ProposalRow proposal, Assistant.Approve input,
                             IssueWorkspace.Detail detail) {
        var note = input == null || input.note() == null ? null : CommandRules.required(input.note(), 2000);
        if (detail.rowVersion() != proposal.issueVersion()) {
            // The issue moved on after the proposal: nothing runs, and the proposal cannot be approved any more.
            dao.decide(proposal.id(), "STALE", session.accountId(), note);
            audit(session, "ASSISTANT_PROPOSAL_DECISION", "ASSISTANT_PROPOSAL", proposal.id(), "STALE",
                    proposal.before(), proposal.after());
            return new AssistantApproval(proposal, note, new Assistant.Decided(proposal.id(), "STALE"), null, null, null, null);
        }
        var after = history.map(proposal.after());
        // The existing business change checks role, state and version again, as the approver; a refusal rolls this back.
        return switch (proposal.kind()) {
            case "DECISION" -> new AssistantApproval(proposal, note, null, new IssueChange.Decide(
                    (String) after.get("decision"), (String) after.get("reason"), null, proposal.issueVersion()),
                    null, null, null);
            case "KNOWLEDGE" -> new AssistantApproval(proposal, note, null, null,
                    new IssueChange.KnowledgeSetting(true, proposal.issueVersion()), null, null);
            case "TRIAGE" -> {
                if (input == null || input.handler() == null) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
                }
                yield new AssistantApproval(proposal, note, null, null, null, "assistant-proposal-" + proposal.id(),
                        new IntakeChange.Triage((String) after.get("type"), (String) after.get("urgency"),
                                UUID.fromString((String) after.get("department_id")), input.handler(), List.of(),
                                cut("VOC 처리 도우미 제안 승인: " + proposal.reason(), 2000), proposal.issueVersion()));
            }
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT);
        };
    }

    @Override
    public Assistant.Decided approved(SessionContext session, AssistantApproval approval) {
        var proposal = approval.proposal();
        dao.decide(proposal.id(), "APPROVED", session.accountId(), approval.note());
        audit(session, "ASSISTANT_PROPOSAL_DECISION", "ASSISTANT_PROPOSAL", proposal.id(), "APPROVED",
                proposal.before(), proposal.after());
        return new Assistant.Decided(proposal.id(), "APPROVED");
    }

    @Override
    public AssistantRejection rejection(SessionContext session, UUID proposalId, Assistant.Reject input) {
        var reason = CommandRules.required(input == null ? null : input.reason(), 2000);
        return new AssistantRejection(owned(session, proposalId), reason);
    }

    @Override
    public Assistant.Decided rejected(SessionContext session, AssistantRejection rejection) {
        var proposal = rejection.proposal();
        dao.decide(proposal.id(), "REJECTED", session.accountId(), rejection.reason());
        audit(session, "ASSISTANT_PROPOSAL_DECISION", "ASSISTANT_PROPOSAL", proposal.id(), "REJECTED",
                proposal.before(), proposal.after());
        return new Assistant.Decided(proposal.id(), "REJECTED");
    }

    /** A proposal of a run this person started, still open. Anyone else's is not found. */
    @Override
    public ProposalRow owned(SessionContext session, UUID proposalId) {
        var proposal = dao.lockProposal(session.organizationId(), proposalId)
                .filter(p -> p.actor().equals(session.accountId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!"PROPOSED".equals(proposal.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return proposal;
    }

    private void audit(SessionContext session, String action, String targetType, UUID target, String reason,
                       String before, String after) {
        auditEvents.record(AuditEvent.allow(session, action, targetType, target).reason(reason).beforeJson(before)
                .afterJson(after));
    }
}
