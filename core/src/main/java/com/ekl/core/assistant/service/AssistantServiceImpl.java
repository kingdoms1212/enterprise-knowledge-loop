// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 반복은 Core에서, 모델을 기다리는 동안 트랜잭션·연결·잠금 없이
// [S090] 2026-12-30 도우미가 다른 영역(이슈·검색)을 BLO로 조합: 도구는 각자 짧은 트랜잭션, 승인은 같은 트랜잭션
package com.ekl.core.assistant.service;

import com.ekl.core.assistant.blo.AssistantRunProgress;
import com.ekl.core.assistant.blo.AssistantTools;
import java.util.List;
import java.util.UUID;

import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.issue.blo.IssueCommandBlo;
import com.ekl.core.issue.blo.IssueIntakeBlo;
import com.ekl.core.issue.blo.IssueWorkspaceBlo;
import com.ekl.core.retrieval.DocumentQuery;
import com.ekl.core.retrieval.blo.DocumentQueryBlo;
import com.ekl.framework.ratelimit.RateLimitedException;
import com.ekl.framework.ratelimit.RateLimiter;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.blo.AssistantBlo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The loop lives here, not in the AI service: the AI service only names the next step, so it never needs to call Core
 * on anyone's behalf. Each phase that touches the database is a short transaction of its own; the model call and the
 * tools (each its own short transaction as the runner, composed here from the issue and search BLOs) run between
 * them with nothing held.
 */
@Service
class AssistantServiceImpl implements AssistantService {
    private final AssistantBlo blo;
    private final CurrentSession sessions;
    private final IssueWorkspaceBlo workspace;
    private final IssueCommandBlo issues;
    private final IssueIntakeBlo intake;
    private final DocumentQueryBlo documents;
    private final CommandBlo commands;
    private final RateLimiter limit;
    private final TransactionTemplate transaction;
    /** The issue reads the tools make, in their own transactions as the issue screens make them (REPEATABLE_READ). */
    private final TransactionTemplate issueRead;
    private final TransactionTemplate issueList;
    private final boolean enabled;

    AssistantServiceImpl(AssistantBlo blo, CurrentSession sessions, IssueWorkspaceBlo workspace, IssueCommandBlo issues,
                         IssueIntakeBlo intake, DocumentQueryBlo documents, CommandBlo commands,
                         @org.springframework.beans.factory.annotation.Qualifier("queryLimit") RateLimiter limit,
                         PlatformTransactionManager transactions,
                         @Value("${ekl.assistant.enabled:false}") boolean enabled) {
        this.blo = blo;
        this.sessions = sessions;
        this.workspace = workspace;
        this.issues = issues;
        this.intake = intake;
        this.documents = documents;
        this.commands = commands;
        this.limit = limit;
        this.enabled = enabled;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.issueRead = new TransactionTemplate(transactions);
        this.issueRead.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.issueList = new TransactionTemplate(transactions);
        this.issueList.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.issueList.setReadOnly(true);
    }

    @Override
    public Assistant.Run run(RequestActor actor, UUID issueId) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var run = transaction.execute(status -> {
            var session = sessions.current(actor);
            return blo.begin(actor, session, issueId, workspace.find(session, issueId));
        });
        var tools = tools(actor);
        while (true) {
            var changed = transaction.execute(status -> blo.unchanged(run, () -> sessions.current(actor)));
            if (changed != null) return stop(run, "STOPPED", changed, null);
            var asked = blo.ask(run);
            if (asked.step() == null) {
                transaction.executeWithoutResult(status -> blo.record(run, "ERROR", null, null, asked.failure(),
                        List.of(), List.of(), asked.latencyMs()));
                return conclude(run, "FAILED", asked.failure(), null);
            }
            var step = asked.step();
            if ("FINAL".equals(step.action())) {
                transaction.executeWithoutResult(status -> blo.record(run, "FINAL", null, null,
                        step.proposal() == null || step.proposal().kind() == null ? "NO_PROPOSAL" : step.proposal().kind(),
                        List.of(), step.flags(), asked.latencyMs()));
                return conclude(run, "PROPOSED", null, step.proposal());
            }
            // The same call twice means the model is going round in circles: stop rather than spend the steps.
            if (blo.repeats(run, step)) return stop(run, "STOPPED", "REPEATED", step.tool());
            var used = blo.use(run, step, tools);
            transaction.executeWithoutResult(status -> blo.record(run, "TOOL", step.tool(), used.done().argument(),
                    used.stop() == null ? used.done().outcome() : used.stop(), used.results(), step.flags(),
                    asked.latencyMs() + used.latencyMs()));
            if (used.stop() != null) return conclude(run, "STOPPED", used.stop(), null);
            if (run.steps() >= AssistantBlo.MAX_STEPS) return conclude(run, "STOPPED", "MAX_STEPS", null);
        }
    }

    private Assistant.Run stop(AssistantRunProgress run, String state, String reason, String tool) {
        if (run.steps() < AssistantBlo.MAX_STEPS) {
            transaction.executeWithoutResult(status -> blo.record(run, "STOP", tool, null, reason, List.of(), List.of(), 0));
        }
        return conclude(run, state, reason, null);
    }

    private Assistant.Run conclude(AssistantRunProgress run, String state, String reason,
                                   com.ekl.core.ai.AssistantPort.Proposal proposal) {
        return transaction.execute(status -> {
            blo.conclude(run, state, reason, proposal);
            return runs(sessions.current(run.actor()), run.issueId()).runs().stream()
                    .filter(view -> view.id().equals(run.id())).findFirst().orElseThrow();
        });
    }

    /** The runner's runs on an issue they can read now. */
    private Assistant.Runs runs(SessionContext session, UUID issueId) {
        if (workspace.find(session, issueId).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return blo.runs(session, issueId, true);
    }

    /**
     * The read-only tools, run as the runner: each its own short transaction that checks permissions again, and the
     * search keeps every model call (embedding, rerank) outside a transaction, like a question on the search screen.
     */
    private AssistantTools tools(RequestActor actor) {
        SessionCheck recheck = () -> sessions.current(actor.sessionId(), actor.accountId());
        return new AssistantTools() {
            @Override
            public List<DocumentQuery.Found> search(String question, int size) {
                take(actor);
                var flow = transaction.execute(status -> {
                    var started = documents.open(new DocumentQuery.Request(question, size, null));
                    var entry = actor.context() != null ? actor.context() : sessions.current(actor);
                    commands.lockOrganizationForQuery(entry.organizationId());
                    documents.start(started, sessions.current(actor));
                    return started;
                });
                documents.understand(flow);
                transaction.executeWithoutResult(status -> documents.retrieve(flow, recheck));
                documents.rerank(flow);
                return transaction.execute(status -> documents.found(flow, recheck));
            }

            @Override
            public List<DocumentQuery.Found> related(UUID resource, String title, int size) {
                take(actor);
                return transaction.execute(status -> documents.related(sessions.current(actor), resource, title, size,
                        recheck));
            }

            @Override
            public java.util.Optional<List<IssueWorkspace.Similar>> similar(UUID issueId) {
                return issueList.execute(status -> workspace.similar(sessions.current(actor), issueId));
            }

            @Override
            public java.util.Optional<IssueWorkspace.Detail> open(UUID issueId) {
                return issueRead.execute(status -> workspace.find(sessions.current(actor), issueId));
            }
        };
    }

    /** One account's questions are counted across every server before any connection, lock or model is used. */
    private void take(RequestActor actor) {
        var decision = limit.take(actor.accountId().toString());
        if (!decision.allowed()) {
            throw new RateLimitedException("QUERY_RATE_LIMITED", decision.retryAfterSeconds());
        }
    }

    @Override
    public Assistant.Runs runs(RequestActor actor, UUID issueId) {
        if (!enabled) return new Assistant.Runs(false, List.of());
        return transaction.execute(status -> runs(sessions.current(actor), issueId));
    }

    @Override
    public Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return transaction.execute(status -> {
            var session = sessions.current(actor);
            var proposal = blo.owned(session, proposalId);
            var detail = workspace.find(session, proposal.issueId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var approval = blo.approval(session, proposal, input, detail);
            if (approval.stale() != null) return approval.stale();
            // The existing business change, as the approver, in this transaction: a refusal rolls the approval back.
            if (approval.decide() != null) issues.decide(session, proposal.issueId(), approval.decide());
            else if (approval.knowledge() != null) issues.setKnowledge(session, proposal.issueId(), approval.knowledge());
            else intake.triage(session, proposal.issueId(), approval.triageKey(), approval.triage());
            return blo.approved(session, approval);
        });
    }

    @Override
    public Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return transaction.execute(status -> {
            var session = sessions.current(actor);
            var rejection = blo.rejection(session, proposalId, input);
            if (workspace.find(session, rejection.proposal().issueId()).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            return blo.rejected(session, rejection);
        });
    }
}
