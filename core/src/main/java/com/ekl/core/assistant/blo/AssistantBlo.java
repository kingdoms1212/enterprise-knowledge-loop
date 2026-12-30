// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 작은 상태 기계의 단계들
package com.ekl.core.assistant.blo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.AssistantPort;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.assistant.Assistant;

/**
 * One run is a small state machine the service drives (R60, review/agent/2026-12-28-voc-assistant-risk-review.md):
 * {@link #begin} (tx) → [{@link #unchanged} → {@link #ask} (model, no tx) → {@link #use} (tool as the runner) →
 * {@link #record} (tx)] at most {@link #MAX_STEPS} times → {@link #conclude} (tx). The model only names the next tool
 * or a final proposal; every tool runs in Core with the runner's own session, and nothing changes business data until
 * the runner approves the proposal ({@link #approve}), which calls the existing business API as the approver.
 */
public interface AssistantBlo {
    int MAX_STEPS = 6;

    /** The state of one run between its phases. Only this package changes it. */
    final class Run {
        final UUID id = UUID.randomUUID();
        final long started = System.nanoTime();
        RequestActor actor;
        SessionContext session;
        long epoch;
        UUID issueId;
        long issueVersion;
        String title;
        String text;
        String prompt;
        String model;
        Map<String, Object> current = Map.of();
        final List<String> tools = new ArrayList<>();
        final List<String> kinds = new ArrayList<>();
        final List<TriagePort.Candidate> departmentKeys = new ArrayList<>();
        final Map<String, Department> departments = new LinkedHashMap<>();
        /** Every key the model has seen, with what it stands for. Only these keys can be opened or cited. */
        final Map<String, Assistant.Result> keys = new LinkedHashMap<>();
        final List<AssistantPort.Done> history = new ArrayList<>();
        int steps;

        Run() {
        }

        public UUID id() {
            return id;
        }

        public int steps() {
            return steps;
        }

        public long startedNanos() {
            return started;
        }
    }

    record Department(UUID id, String name) {}

    /** What the model answered for one step, or why it could not. */
    record Asked(AssistantPort.Step step, String failure, int latencyMs) {}

    /** A tool that ran: the step to record, and a reason to stop the run (null to go on). */
    record Used(AssistantPort.Done done, List<Assistant.Result> results, String stop, int latencyMs) {}

    /** Checks the issue and the runner, then stores a RUNNING run (tx). */
    Run begin(RequestActor actor, UUID issueId);

    /** Null while the runner's session and the organization's permissions are what they were at the start (tx). */
    String unchanged(Run run);

    /** Asks the model for the next step with no transaction, lock or connection held. */
    Asked ask(Run run);

    /** True when the model asks for a call it already made. */
    boolean repeats(Run run, AssistantPort.Step step);

    /**
     * Runs one read-only tool as the runner; each service it calls checks permissions in its own short transaction.
     * The step joins the history the model sees next unless it stops the run.
     */
    Used use(Run run, AssistantPort.Step step);

    /** Stores one step (tx). kind is TOOL, FINAL, ERROR or STOP. */
    void record(Run run, String kind, String tool, String argument, String outcome, List<Assistant.Result> results,
                List<String> flags, int latencyMs);

    /** Ends the run: stores the proposal when there is a valid one, the final state and the audit record (tx). */
    Assistant.Run conclude(Run run, String state, String stopReason, AssistantPort.Proposal proposal);

    /** This person's runs on the issue, every title checked again against what they can read now (tx). */
    Assistant.Runs runs(RequestActor actor, UUID issueId, boolean enabled);

    /** Runs the existing business API as the approver, or marks the proposal STALE when the issue changed (tx). */
    Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input);

    Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input);
}
