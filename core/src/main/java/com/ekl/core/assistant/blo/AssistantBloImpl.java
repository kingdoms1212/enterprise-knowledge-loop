// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 도구는 실행자 본인 세션 권한으로, 제안은 승인 후 기존 업무 API로
// [S083] 2026-12-30 관계 따라가기 도구(follow_relation, 설정값): 검색 결과에서 지식그래프로 이어진 자료를 담당자 권한으로
package com.ekl.core.assistant.blo;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandRules;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.AssistantPort;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.dao.AssistantDao;
import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.issue.service.IssueCommandService;
import com.ekl.core.issue.service.IssueIntakeService;
import com.ekl.core.issue.service.IssueWorkspaceService;
import com.ekl.core.retrieval.OutputGuard;
import com.ekl.core.retrieval.service.DocumentQueryService;
import com.ekl.framework.ratelimit.RateLimitedException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
class AssistantBloImpl implements AssistantBlo {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AssistantBloImpl.class);
    private static final int RESULT_TEXT = 600;
    private static final int SEARCH_LIMIT = 5;
    private static final int RELATED_LIMIT = 3;
    private static final int RUNS_SHOWN = 5;

    private final LoginService login;
    private final AuthorizationService authorization;
    private final AssistantDao dao;
    private final IssueWorkspaceService workspace;
    private final IssueCommandService issues;
    private final IssueIntakeService intake;
    private final DocumentQueryService documents;
    private final ObjectProvider<AssistantPort> model;
    private final JsonMapper json;
    private final String prompt;
    private final Duration deadline;
    private final boolean followRelation;

    AssistantBloImpl(LoginService login, AuthorizationService authorization, AssistantDao dao,
                     IssueWorkspaceService workspace, IssueCommandService issues, IssueIntakeService intake,
                     DocumentQueryService documents, ObjectProvider<AssistantPort> model, JsonMapper json,
                     @Value("${ekl.assistant.prompt:voc-assistant-v2}") String prompt,
                     @Value("${ekl.assistant.deadline:120s}") Duration deadline,
                     @Value("${ekl.assistant.follow-relation:false}") boolean followRelation) {
        this.followRelation = followRelation;
        this.login = login;
        this.authorization = authorization;
        this.dao = dao;
        this.workspace = workspace;
        this.issues = issues;
        this.intake = intake;
        this.documents = documents;
        this.model = model;
        this.json = json;
        this.prompt = prompt;
        this.deadline = deadline;
    }

    @Override
    public Run begin(RequestActor actor, UUID issueId) {
        var session = login.current(actor);
        // The runner must be able to read the issue now (no emergency access) and act on it in some way; the tools
        // and proposal kinds follow what the existing screens already allow this person.
        var detail = workspace.find(actor, issueId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if ("CLOSED".equals(detail.issue().state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var run = new Run();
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
                run.departments.put(candidate.key(), new Department(department.id(), department.name()));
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
    public String unchanged(Run run) {
        if (System.nanoTime() - run.started > deadline.toNanos()) return "TIMEOUT";
        try {
            // A changed assignment (concurrent jobs), a revoked session or a permission change anywhere in the
            // organization stops the run: the tools would otherwise keep reading with what the run started with.
            if (!login.current(run.actor).equals(run.session)) return "SESSION_CHANGED";
        } catch (RuntimeException expired) {
            return "SESSION_CHANGED";
        }
        return dao.policyEpoch(run.session.organizationId()) == run.epoch ? null : "POLICY_CHANGED";
    }

    @Override
    public Asked ask(Run run) {
        var port = model.getIfAvailable();
        long started = System.nanoTime();
        if (port == null) return new Asked(null, "AI_UNAVAILABLE", 0);
        try {
            var step = port.step(run.prompt, new AssistantPort.Material(run.title, run.text, List.copyOf(run.tools),
                    List.copyOf(run.kinds), List.copyOf(run.departmentKeys), List.copyOf(run.history),
                    MAX_STEPS - run.steps));
            run.model = step.model();
            return new Asked(step, null, millis(started));
        } catch (AiCallFailure failure) {
            return new Asked(null, failure.getMessage(), millis(started));
        }
    }

    @Override
    public boolean repeats(Run run, AssistantPort.Step step) {
        return run.history.stream().anyMatch(done -> done.tool().equals(step.tool())
                && Objects.equals(done.argument(), step.argument()));
    }

    @Override
    public Used use(Run run, AssistantPort.Step step) {
        long started = System.nanoTime();
        var argument = step.argument() == null ? null : cut(step.argument().strip(), 200);
        var found = new ArrayList<AssistantPort.Result>();
        var shown = new ArrayList<Assistant.Result>();
        String outcome = "OK";
        String stop = null;
        switch (step.tool()) {
            case "search" -> {
                if (argument == null || argument.isEmpty()) {
                    outcome = "INVALID_ARGUMENT";
                    break;
                }
                List<com.ekl.core.retrieval.DocumentQuery.Found> hits;
                try {
                    hits = documents.searchForAssistant(run.actor, argument, SEARCH_LIMIT);
                } catch (RateLimitedException limited) {
                    outcome = "RATE_LIMITED";
                    stop = "RATE_LIMITED";
                    break;
                }
                if (hits == null) {
                    outcome = "PERMISSION_CHANGED";
                    stop = "POLICY_CHANGED";
                    break;
                }
                for (var hit : hits) {
                    var key = next(run, "s");
                    var result = new Assistant.Result(key, hit.type(), hit.resource(), cut(hit.title(), 300));
                    run.keys.put(key, result);
                    shown.add(result);
                    found.add(new AssistantPort.Result(key, hit.type(), result.title(), cut(hit.text(), RESULT_TEXT)));
                }
            }
            case "follow_relation" -> {
                var known = argument == null ? null : run.keys.get(argument);
                if (known == null || "ISSUE".equals(known.kind())) {
                    outcome = "INVALID_ARGUMENT";
                    break;
                }
                List<com.ekl.core.retrieval.DocumentQuery.Found> hits;
                try {
                    hits = documents.relatedForAssistant(run.actor, known.id(), known.title(), RELATED_LIMIT);
                } catch (RateLimitedException limited) {
                    outcome = "RATE_LIMITED";
                    stop = "RATE_LIMITED";
                    break;
                }
                if (hits == null) {
                    outcome = "PERMISSION_CHANGED";
                    stop = "POLICY_CHANGED";
                    break;
                }
                for (var hit : hits) {
                    var key = next(run, "s");
                    var result = new Assistant.Result(key, hit.type(), hit.resource(), cut(hit.title(), 300));
                    run.keys.put(key, result);
                    shown.add(result);
                    found.add(new AssistantPort.Result(key, hit.type(), result.title(), cut(hit.text(), RESULT_TEXT)));
                }
            }
            case "similar_issues" -> {
                var similar = workspace.similar(run.actor, run.issueId);
                if (similar.isEmpty()) {
                    outcome = "NOT_FOUND";
                    stop = "ISSUE_NOT_READABLE";
                    break;
                }
                for (var item : similar.get()) {
                    var key = next(run, "i");
                    var row = item.issue();
                    var result = new Assistant.Result(key, "ISSUE", row.id(), cut(row.title(), 300));
                    run.keys.put(key, result);
                    shown.add(result);
                    found.add(new AssistantPort.Result(key, "ISSUE", result.title(),
                            "상태: " + row.state() + (row.closeType() == null ? "" : ", 종결: " + row.closeType())
                                    + ", 비슷한 정도: " + item.level()));
                }
            }
            case "open_issue" -> {
                var known = argument == null ? null : run.keys.get(argument);
                if (known == null || !"ISSUE".equals(known.kind())) {
                    outcome = "INVALID_ARGUMENT";
                    break;
                }
                // Opened again as the runner: a permission revoked since the list was made hides it now.
                var detail = workspace.find(run.actor, known.id());
                if (detail.isEmpty()) {
                    outcome = "NOT_FOUND";
                    break;
                }
                shown.add(known);
                found.add(new AssistantPort.Result(known.key(), "ISSUE", known.title(), record(detail.get())));
            }
            default -> outcome = "INVALID_ARGUMENT";
        }
        if ("OK".equals(outcome) && found.isEmpty()) outcome = "EMPTY";
        var done = new AssistantPort.Done(run.steps + 1, step.tool(), argument,
                "OK".equals(outcome) || "EMPTY".equals(outcome) || "NOT_FOUND".equals(outcome)
                        || "INVALID_ARGUMENT".equals(outcome) ? outcome : "NOT_FOUND", found);
        if (stop == null) run.history.add(done);
        return new Used(done, shown, stop, millis(started));
    }

    @Override
    public void record(Run run, String kind, String tool, String argument, String outcome,
                       List<Assistant.Result> results, List<String> flags, int latencyMs) {
        run.steps++;
        dao.addStep(run.id, new AssistantDao.StepRow(run.steps, kind, tool, argument, outcome, json.writeValueAsString(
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
    public Assistant.Run conclude(Run run, String state, String stopReason, AssistantPort.Proposal proposal) {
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
        dao.audit(run.session, "ASSISTANT_RUN", "ISSUE", run.issueId, finalState, null, json.writeValueAsString(meta));
        return runs(run.actor, run.issueId, true).runs().stream().filter(view -> view.id().equals(run.id)).findFirst()
                .orElseThrow();
    }

    /** before and after of a proposal Core accepts, or null when it names a kind, key or value this run never gave. */
    private List<Map<String, Object>> check(Run run, AssistantPort.Proposal proposal) {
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
    public Assistant.Runs runs(RequestActor actor, UUID issueId, boolean enabled) {
        var session = login.current(actor);
        if (workspace.find(actor, issueId).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var runs = new ArrayList<Assistant.Run>();
        var readable = new LinkedHashMap<UUID, Boolean>();
        for (var row : dao.runs(issueId, session.accountId(), RUNS_SHOWN)) {
            var steps = dao.steps(row.id()).stream().map(step -> new Assistant.Step(step.step(), step.kind(), step.tool(),
                    step.argument(), step.outcome(), visible(session, readable, results(step.results())), step.flags(),
                    step.latencyMs())).toList();
            var proposal = dao.proposalOfRun(row.id()).map(p -> {
                var all = new LinkedHashMap<String, Assistant.Result>();
                steps.forEach(step -> step.results().forEach(result -> all.put(result.key(), result)));
                var evidence = strings(p.evidence()).stream().map(all::get).filter(Objects::nonNull).toList();
                return new Assistant.Proposal(p.id(), p.kind(), map(p.before()), map(p.after()), p.reason(), evidence,
                        p.state(), p.decisionNote());
            }).orElse(null);
            runs.add(new Assistant.Run(row.id(), row.state(), row.stopReason(), row.steps(), row.model(),
                    row.promptVersion(), row.startedAt(), row.finishedAt(), steps, proposal));
        }
        return new Assistant.Runs(enabled, runs);
    }

    /** Titles the reader cannot open now are hidden; the key and kind stay so the record still reads in order. */
    private List<Assistant.Result> visible(com.ekl.framework.session.SessionContext session, Map<UUID, Boolean> cache,
                                           List<Assistant.Result> results) {
        return results.stream().map(result -> {
            boolean allowed = cache.computeIfAbsent(result.id(), id -> {
                var access = authorization.checkRead(session, id, result.kind());
                return access.allowed() && !access.emergency();
            });
            return allowed ? result : new Assistant.Result(result.key(), result.kind(), null, null);
        }).toList();
    }

    @Override
    public Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input) {
        var session = login.current(actor);
        var proposal = owned(session, proposalId);
        var detail = workspace.find(actor, proposal.issueId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var note = input == null || input.note() == null ? null : CommandRules.required(input.note(), 2000);
        if (detail.rowVersion() != proposal.issueVersion()) {
            // The issue moved on after the proposal: nothing runs, and the proposal cannot be approved any more.
            dao.decide(proposalId, "STALE", session.accountId(), note);
            dao.audit(session, "ASSISTANT_PROPOSAL_DECISION", "ASSISTANT_PROPOSAL", proposalId, "STALE",
                    proposal.before(), proposal.after());
            return new Assistant.Decided(proposalId, "STALE");
        }
        var after = map(proposal.after());
        // The existing API checks role, state and version again, as the approver; a refusal rolls this back.
        switch (proposal.kind()) {
            case "DECISION" -> issues.decide(actor, proposal.issueId(), new IssueChange.Decide(
                    (String) after.get("decision"), (String) after.get("reason"), null, proposal.issueVersion()));
            case "KNOWLEDGE" -> issues.setKnowledge(actor, proposal.issueId(),
                    new IssueChange.KnowledgeSetting(true, proposal.issueVersion()));
            case "TRIAGE" -> {
                if (input == null || input.handler() == null) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
                }
                intake.triage(actor, proposal.issueId(), "assistant-proposal-" + proposalId, new IntakeChange.Triage(
                        (String) after.get("type"), (String) after.get("urgency"),
                        UUID.fromString((String) after.get("department_id")), input.handler(), List.of(),
                        cut("VOC 처리 도우미 제안 승인: " + proposal.reason(), 2000), proposal.issueVersion()));
            }
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        dao.decide(proposalId, "APPROVED", session.accountId(), note);
        dao.audit(session, "ASSISTANT_PROPOSAL_DECISION", "ASSISTANT_PROPOSAL", proposalId, "APPROVED",
                proposal.before(), proposal.after());
        return new Assistant.Decided(proposalId, "APPROVED");
    }

    @Override
    public Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input) {
        var session = login.current(actor);
        var reason = CommandRules.required(input == null ? null : input.reason(), 2000);
        var proposal = owned(session, proposalId);
        if (workspace.find(actor, proposal.issueId()).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        dao.decide(proposalId, "REJECTED", session.accountId(), reason);
        dao.audit(session, "ASSISTANT_PROPOSAL_DECISION", "ASSISTANT_PROPOSAL", proposalId, "REJECTED",
                proposal.before(), proposal.after());
        return new Assistant.Decided(proposalId, "REJECTED");
    }

    /** A proposal of a run this person started, still open. Anyone else's is not found. */
    private AssistantDao.ProposalRow owned(com.ekl.framework.session.SessionContext session, UUID proposalId) {
        var proposal = dao.lockProposal(session.organizationId(), proposalId)
                .filter(p -> p.actor().equals(session.accountId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!"PROPOSED".equals(proposal.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return proposal;
    }

    /** A closed issue's own record for the model: what was decided and how it ended, cut to a short text. */
    private static String record(IssueWorkspace.Detail detail) {
        var text = new StringBuilder();
        text.append("상태: ").append(detail.issue().state());
        if (detail.type() != null) text.append(", 유형: ").append(detail.type());
        if (detail.decision() != null) {
            text.append("\n결정: ").append(detail.decision().description());
            if (detail.decision().reason() != null) text.append("\n결정 이유: ").append(detail.decision().reason());
        }
        if (detail.outcome() != null && detail.outcome().summary() != null) {
            text.append("\n처리 결과: ").append(detail.outcome().summary());
        }
        if (detail.closeNote() != null) text.append("\n종결 메모: ").append(detail.closeNote());
        if (detail.cleanText() != null) text.append("\nVOC: ").append(detail.cleanText());
        return cut(text.toString(), RESULT_TEXT);
    }

    private List<Assistant.Result> results(String stored) {
        return json.readValue(stored, new TypeReference<List<Assistant.Result>>() {});
    }

    private Map<String, Object> map(String stored) {
        return json.readValue(stored, new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private List<String> strings(String stored) {
        return json.readValue(stored, new TypeReference<List<String>>() {});
    }

    private static String next(Run run, String prefix) {
        return prefix + (run.keys.keySet().stream().filter(key -> key.startsWith(prefix)).count() + 1);
    }

    private static String cut(String value, int length) {
        if (value == null) return "";
        return value.length() <= length ? value : value.substring(0, length);
    }

    private static int millis(long started) {
        return (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
    }
}
