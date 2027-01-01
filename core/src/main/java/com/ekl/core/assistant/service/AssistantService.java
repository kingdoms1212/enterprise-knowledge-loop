// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미
// [S108] 2027-01-01 실행 반복(모델 묻기·도구)은 AssistantFlow로, 여기는 DB 단계(시작·확인·기록·마무리)와 승인·거절
package com.ekl.core.assistant.service;

import java.util.List;
import java.util.UUID;

import com.ekl.core.ai.AssistantPort;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.AssistantRunProgress;
import com.ekl.framework.session.RequestActor;

/**
 * The database phases of an assistant run, each its own short transaction; the flow (AssistantFlow) runs them with the
 * model and tool calls between them. Approving and rejecting a proposal are one transaction each.
 */
public interface AssistantService {
    /** Checks the issue and the runner and stores a RUNNING run. Not found when the runner cannot read the issue. */
    AssistantRunProgress begin(RequestActor actor, UUID issueId);

    /** Null while the runner's session and the organization's permissions are what they were at the start. */
    String unchanged(RequestActor actor, AssistantRunProgress run);

    /** Stores one step. kind is TOOL, FINAL, ERROR or STOP. */
    void record(AssistantRunProgress run, String kind, String tool, String argument, String outcome,
                List<Assistant.Result> results, List<String> flags, int latencyMs);

    /** Ends the run (proposal when valid, final state, audit record) and returns it as the runner sees it. */
    Assistant.Run conclude(AssistantRunProgress run, String state, String reason, AssistantPort.Proposal proposal);

    Assistant.Runs runs(RequestActor actor, UUID issueId);

    Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input);

    Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input);
}
