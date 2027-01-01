// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 반복은 Core에서, 모델을 기다리는 동안 트랜잭션·연결·잠금 없이
// [S108] 2027-01-01 Service의 TransactionTemplate 반복과 BLO의 모델 호출을 flow로(모델은 flow가 포트로 직접)
package com.ekl.core.assistant.flow;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.AssistantPort;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.AssistantAsked;
import com.ekl.core.assistant.AssistantRunProgress;
import com.ekl.core.assistant.AssistantTools;
import com.ekl.core.assistant.service.AssistantService;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.issue.service.IssueService;
import com.ekl.core.retrieval.DocumentQuery;
import com.ekl.core.retrieval.flow.DocumentQueryFlow;
import com.ekl.core.retrieval.service.DocumentQueryService;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.ratelimit.RateLimitedException;
import com.ekl.framework.ratelimit.RateLimiter;
import com.ekl.framework.session.RequestActor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.ekl.core.assistant.AssistantText.MAX_STEPS;
import static com.ekl.core.assistant.AssistantText.millis;

@Component
class AssistantFlowImpl implements AssistantFlow {
    private final AssistantService runs;
    private final IssueService issues;
    private final DocumentQueryFlow questions;
    private final DocumentQueryService phases;
    private final ObjectProvider<AssistantPort> model;
    private final RateLimiter limit;
    private final boolean enabled;

    AssistantFlowImpl(AssistantService runs, IssueService issues, DocumentQueryFlow questions,
                      DocumentQueryService phases, ObjectProvider<AssistantPort> model,
                      @Qualifier("queryLimit") RateLimiter limit,
                      @Value("${ekl.assistant.enabled:false}") boolean enabled) {
        this.runs = runs;
        this.issues = issues;
        this.questions = questions;
        this.phases = phases;
        this.model = model;
        this.limit = limit;
        this.enabled = enabled;
    }

    @Override
    public Assistant.Run run(RequestActor actor, UUID issueId) {
        if (!enabled) throw new NotFoundException();
        var run = runs.begin(actor, issueId);
        var tools = tools(actor);
        while (true) {
            var changed = runs.unchanged(actor, run);
            if (changed != null) return stop(run, "STOPPED", changed, null);
            var asked = ask(run);
            if (asked.step() == null) {
                runs.record(run, "ERROR", null, null, asked.failure(), List.of(), List.of(), asked.latencyMs());
                return runs.conclude(run, "FAILED", asked.failure(), null);
            }
            var step = asked.step();
            if ("FINAL".equals(step.action())) {
                runs.record(run, "FINAL", null, null,
                        step.proposal() == null || step.proposal().kind() == null ? "NO_PROPOSAL" : step.proposal().kind(),
                        List.of(), step.flags(), asked.latencyMs());
                return runs.conclude(run, "PROPOSED", null, step.proposal());
            }
            // The same call twice means the model is going round in circles: stop rather than spend the steps.
            if (repeats(run, step)) return stop(run, "STOPPED", "REPEATED", step.tool());
            var used = AssistantToolStep.use(run, step, tools);
            runs.record(run, "TOOL", step.tool(), used.done().argument(),
                    used.stop() == null ? used.done().outcome() : used.stop(), used.results(), step.flags(),
                    asked.latencyMs() + used.latencyMs());
            if (used.stop() != null) return runs.conclude(run, "STOPPED", used.stop(), null);
            if (run.steps() >= MAX_STEPS) return runs.conclude(run, "STOPPED", "MAX_STEPS", null);
        }
    }

    private Assistant.Run stop(AssistantRunProgress run, String state, String reason, String tool) {
        if (run.steps() < MAX_STEPS) runs.record(run, "STOP", tool, null, reason, List.of(), List.of(), 0);
        return runs.conclude(run, state, reason, null);
    }

    /** Asks the model for the next step with no transaction, lock or connection held. */
    private AssistantAsked ask(AssistantRunProgress run) {
        var port = model.getIfAvailable();
        long started = System.nanoTime();
        if (port == null) return new AssistantAsked(null, "AI_UNAVAILABLE", 0);
        try {
            var step = port.step(run.prompt(), new AssistantPort.Material(run.title(), run.text(),
                    List.copyOf(run.tools()), List.copyOf(run.kinds()), List.copyOf(run.departmentKeys()),
                    List.copyOf(run.history()), MAX_STEPS - run.steps()));
            run.setModel(step.model());
            return new AssistantAsked(step, null, millis(started));
        } catch (AiCallFailure failure) {
            return new AssistantAsked(null, failure.getMessage(), millis(started));
        }
    }

    /** True when the model asks for a call it already made. */
    private static boolean repeats(AssistantRunProgress run, AssistantPort.Step step) {
        return run.history().stream().anyMatch(done -> done.tool().equals(step.tool())
                && Objects.equals(done.argument(), step.argument()));
    }

    /**
     * The read-only tools, run as the runner: each a Service call with its own short transaction that checks
     * permissions again, and the search keeps every model call (embedding, rerank) outside a transaction, like a
     * question on the search screen.
     */
    private AssistantTools tools(RequestActor actor) {
        return new AssistantTools() {
            @Override
            public List<DocumentQuery.Found> search(String question, int size) {
                return questions.search(actor, new DocumentQuery.Request(question, size, null));
            }

            @Override
            public List<DocumentQuery.Found> related(UUID resource, String title, int size) {
                take(actor);
                return phases.related(actor, resource, title, size);
            }

            @Override
            public Optional<List<IssueWorkspace.Similar>> similar(UUID issueId) {
                return issues.similar(actor, issueId);
            }

            @Override
            public Optional<IssueWorkspace.Detail> open(UUID issueId) {
                return issues.find(actor, issueId);
            }
        };
    }

    /** One account's questions are counted across every server before any connection, lock or model is used. */
    private void take(RequestActor actor) {
        var decision = limit.take(actor.accountId().toString());
        if (!decision.allowed()) {
            throw new RateLimitedException(ErrorCode.QUERY_RATE_LIMITED, decision.retryAfterSeconds());
        }
    }
}
