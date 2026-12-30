// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 작은 상태 기계의 단계들
// [S090] 2026-12-30 다른 영역(이슈·검색) 호출은 Service가 조합: 도구는 Tools로 받고, 승인은 Service가 이슈 BLO로 실행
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
 * the runner approves the proposal ({@link #approval}), and the Service runs the existing business change as the
 * approver.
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

        public RequestActor actor() {
            return actor;
        }

        public UUID issueId() {
            return issueId;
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

    /**
     * The tools a run may use, run by the Service as the runner: each reads with the runner's own session and checks
     * permissions in its own short transaction. Null from search or related means a permission changed.
     */
    interface Tools {
        List<com.ekl.core.retrieval.DocumentQuery.Found> search(String question, int limit);

        List<com.ekl.core.retrieval.DocumentQuery.Found> related(UUID resource, String title, int limit);

        java.util.Optional<List<com.ekl.core.issue.IssueWorkspace.Similar>> similar(UUID issueId);

        java.util.Optional<com.ekl.core.issue.IssueWorkspace.Detail> open(UUID issueId);
    }

    /** A proposal the approver may act on, and the business change it asks for (null when it went STALE). */
    record Approval(com.ekl.core.assistant.dao.AssistantDao.ProposalRow proposal, String note, Assistant.Decided stale,
                    com.ekl.core.issue.IssueChange.Decide decide,
                    com.ekl.core.issue.IssueChange.KnowledgeSetting knowledge, String triageKey,
                    com.ekl.core.issue.IntakeChange.Triage triage) {}

    /** A proposal to reject and the reason, checked. */
    record Rejection(com.ekl.core.assistant.dao.AssistantDao.ProposalRow proposal, String reason) {}

    /**
     * Checks the issue (read by the Service as the runner) and the runner, then stores a RUNNING run (tx). Not found
     * when the runner cannot read the issue now.
     */
    Run begin(RequestActor actor, SessionContext session, UUID issueId,
              java.util.Optional<com.ekl.core.issue.IssueWorkspace.Detail> detail);

    /**
     * Null while the runner's session and the organization's permissions are what they were at the start (tx). The
     * Service passes how to read the session now.
     */
    String unchanged(Run run, com.ekl.framework.session.SessionCheck current);

    /** Asks the model for the next step with no transaction, lock or connection held. */
    Asked ask(Run run);

    /** True when the model asks for a call it already made. */
    boolean repeats(Run run, AssistantPort.Step step);

    /**
     * Runs one read-only tool as the runner; each service it calls checks permissions in its own short transaction.
     * The step joins the history the model sees next unless it stops the run.
     */
    Used use(Run run, AssistantPort.Step step, Tools tools);

    /** Stores one step (tx). kind is TOOL, FINAL, ERROR or STOP. */
    void record(Run run, String kind, String tool, String argument, String outcome, List<Assistant.Result> results,
                List<String> flags, int latencyMs);

    /** Ends the run: stores the proposal when there is a valid one, the final state and the audit record (tx). */
    void conclude(Run run, String state, String stopReason, AssistantPort.Proposal proposal);

    /**
     * This person's runs on the issue, every title checked again against what they can read now (tx). The Service
     * checked first that they can read the issue.
     */
    Assistant.Runs runs(SessionContext session, UUID issueId, boolean enabled);

    /** A proposal of a run this person started, still open, locked; anyone else's is not found. */
    com.ekl.core.assistant.dao.AssistantDao.ProposalRow owned(SessionContext session, UUID proposalId);

    /**
     * The business change the approval asks for, or the proposal marked STALE when the issue changed (tx). The
     * Service then runs that change with the issue BLOs as the approver, in the same transaction.
     */
    Approval approval(SessionContext session, com.ekl.core.assistant.dao.AssistantDao.ProposalRow proposal,
                      Assistant.Approve input, com.ekl.core.issue.IssueWorkspace.Detail detail);

    /** Marks an approved proposal and records the decision (tx). */
    Assistant.Decided approved(SessionContext session, Approval approval);

    /** Checks the reason and the proposal (locked) before the Service checks the issue is still readable. */
    Rejection rejection(SessionContext session, UUID proposalId, Assistant.Reject input);

    Assistant.Decided rejected(SessionContext session, Rejection rejection);
}
