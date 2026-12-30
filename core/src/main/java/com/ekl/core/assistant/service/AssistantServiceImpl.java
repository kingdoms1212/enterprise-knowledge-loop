// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 반복은 Core에서, 모델을 기다리는 동안 트랜잭션·연결·잠금 없이
package com.ekl.core.assistant.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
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
 * tools (which use the services' own transactions as the runner) run between them with nothing held.
 */
@Service
class AssistantServiceImpl implements AssistantService {
    private final AssistantBlo blo;
    private final TransactionTemplate transaction;
    private final boolean enabled;

    AssistantServiceImpl(AssistantBlo blo, PlatformTransactionManager transactions,
                         @Value("${ekl.assistant.enabled:false}") boolean enabled) {
        this.blo = blo;
        this.enabled = enabled;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Override
    public Assistant.Run run(RequestActor actor, UUID issueId) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var run = transaction.execute(status -> blo.begin(actor, issueId));
        while (true) {
            var changed = transaction.execute(status -> blo.unchanged(run));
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
            var used = blo.use(run, step);
            transaction.executeWithoutResult(status -> blo.record(run, "TOOL", step.tool(), used.done().argument(),
                    used.stop() == null ? used.done().outcome() : used.stop(), used.results(), step.flags(),
                    asked.latencyMs() + used.latencyMs()));
            if (used.stop() != null) return conclude(run, "STOPPED", used.stop(), null);
            if (run.steps() >= AssistantBlo.MAX_STEPS) return conclude(run, "STOPPED", "MAX_STEPS", null);
        }
    }

    private Assistant.Run stop(AssistantBlo.Run run, String state, String reason, String tool) {
        if (run.steps() < AssistantBlo.MAX_STEPS) {
            transaction.executeWithoutResult(status -> blo.record(run, "STOP", tool, null, reason, List.of(), List.of(), 0));
        }
        return conclude(run, state, reason, null);
    }

    private Assistant.Run conclude(AssistantBlo.Run run, String state, String reason,
                                   com.ekl.core.ai.AssistantPort.Proposal proposal) {
        return transaction.execute(status -> blo.conclude(run, state, reason, proposal));
    }

    @Override
    public Assistant.Runs runs(RequestActor actor, UUID issueId) {
        if (!enabled) return new Assistant.Runs(false, List.of());
        return transaction.execute(status -> blo.runs(actor, issueId, true));
    }

    @Override
    public Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return transaction.execute(status -> blo.approve(actor, proposalId, input));
    }

    @Override
    public Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return transaction.execute(status -> blo.reject(actor, proposalId, input));
    }
}
