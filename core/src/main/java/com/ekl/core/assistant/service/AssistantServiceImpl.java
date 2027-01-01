// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 반복은 Core에서, 모델을 기다리는 동안 트랜잭션·연결·잠금 없이
// [S090] 2026-12-30 도우미가 다른 영역(이슈·검색)을 BLO로 조합: 도구는 각자 짧은 트랜잭션, 승인은 같은 트랜잭션
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S108] 2027-01-01 TransactionTemplate 반복은 AssistantFlow로, 단계마다 선언적 트랜잭션(READ_COMMITTED, 전과 같음)
package com.ekl.core.assistant.service;

import java.util.List;
import java.util.UUID;

import com.ekl.core.ai.AssistantPort;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.AssistantRunProgress;
import com.ekl.core.assistant.blo.AssistantBlo;
import com.ekl.core.issue.blo.IssueCommandBlo;
import com.ekl.core.issue.blo.IssueIntakeBlo;
import com.ekl.core.issue.blo.IssueWorkspaceBlo;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AssistantServiceImpl implements AssistantService {
    private final AssistantBlo blo;
    private final CurrentSession sessions;
    private final IssueWorkspaceBlo workspace;
    private final IssueCommandBlo issues;
    private final IssueIntakeBlo intake;
    private final boolean enabled;

    AssistantServiceImpl(AssistantBlo blo, CurrentSession sessions, IssueWorkspaceBlo workspace, IssueCommandBlo issues,
                         IssueIntakeBlo intake, @Value("${ekl.assistant.enabled:false}") boolean enabled) {
        this.blo = blo;
        this.sessions = sessions;
        this.workspace = workspace;
        this.issues = issues;
        this.intake = intake;
        this.enabled = enabled;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssistantRunProgress begin(RequestActor actor, UUID issueId) {
        if (!enabled) throw new NotFoundException();
        var session = sessions.current(actor);
        return blo.begin(actor, session, issueId, workspace.find(session, issueId));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public String unchanged(RequestActor actor, AssistantRunProgress run) {
        return blo.unchanged(run, () -> sessions.current(actor));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void record(AssistantRunProgress run, String kind, String tool, String argument, String outcome,
                       List<Assistant.Result> results, List<String> flags, int latencyMs) {
        blo.record(run, kind, tool, argument, outcome, results, flags, latencyMs);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Assistant.Run conclude(AssistantRunProgress run, String state, String reason,
                                  AssistantPort.Proposal proposal) {
        blo.conclude(run, state, reason, proposal);
        return runs(sessions.current(run.actor()), run.issueId()).runs().stream()
                .filter(view -> view.id().equals(run.id())).findFirst().orElseThrow();
    }

    /** The runner's runs on an issue they can read now. */
    private Assistant.Runs runs(SessionContext session, UUID issueId) {
        if (workspace.find(session, issueId).isEmpty()) throw new NotFoundException();
        return blo.runs(session, issueId, true);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Assistant.Runs runs(RequestActor actor, UUID issueId) {
        if (!enabled) return new Assistant.Runs(false, List.of());
        return runs(sessions.current(actor), issueId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input) {
        if (!enabled) throw new NotFoundException();
        var session = sessions.current(actor);
        var proposal = blo.owned(session, proposalId);
        var detail = workspace.find(session, proposal.issueId())
                .orElseThrow(() -> new NotFoundException());
        var approval = blo.approval(session, proposal, input, detail);
        if (approval.stale() != null) return approval.stale();
        // The existing business change, as the approver, in this transaction: a refusal rolls the approval back.
        if (approval.decide() != null) issues.decide(session, proposal.issueId(), approval.decide());
        else if (approval.knowledge() != null) issues.setKnowledge(session, proposal.issueId(), approval.knowledge());
        else intake.triage(session, proposal.issueId(), approval.triageKey(), approval.triage());
        return blo.approved(session, approval);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input) {
        if (!enabled) throw new NotFoundException();
        var session = sessions.current(actor);
        var rejection = blo.rejection(session, proposalId, input);
        if (workspace.find(session, rejection.proposal().issueId()).isEmpty()) {
            throw new NotFoundException();
        }
        return blo.rejected(session, rejection);
    }
}
