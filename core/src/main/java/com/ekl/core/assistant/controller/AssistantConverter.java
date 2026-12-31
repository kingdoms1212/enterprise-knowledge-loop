// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.assistant.controller;

import com.ekl.core.assistant.Assistant;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class AssistantConverter {
    private AssistantConverter() {
    }

    static Assistant.Approve model(AssistantApproveRequest r) {
        if (r == null) return null;
        return new Assistant.Approve(
                r.handler(),
                r.note());
    }

    static AssistantDecidedResponse response(Assistant.Decided m) {
        if (m == null) return null;
        return new AssistantDecidedResponse(
                m.proposalId(),
                m.state());
    }

    static AssistantProposalResponse response(Assistant.Proposal m) {
        if (m == null) return null;
        return new AssistantProposalResponse(
                m.id(),
                m.kind(),
                m.before(),
                m.after(),
                m.reason(),
                Convert.list(m.evidence(), x0 -> response(x0)),
                m.state(),
                m.decisionNote());
    }

    static Assistant.Reject model(AssistantRejectRequest r) {
        if (r == null) return null;
        return new Assistant.Reject(
                r.reason());
    }

    static AssistantResultResponse response(Assistant.Result m) {
        if (m == null) return null;
        return new AssistantResultResponse(
                m.key(),
                m.kind(),
                m.id(),
                m.title());
    }

    static AssistantRunResponse response(Assistant.Run m) {
        if (m == null) return null;
        return new AssistantRunResponse(
                m.id(),
                m.state(),
                m.stopReason(),
                m.steps(),
                m.model(),
                m.promptVersion(),
                m.startedAt(),
                m.finishedAt(),
                Convert.list(m.history(), x0 -> response(x0)),
                response(m.proposal()));
    }

    static AssistantRunsResponse response(Assistant.Runs m) {
        if (m == null) return null;
        return new AssistantRunsResponse(
                m.enabled(),
                Convert.list(m.runs(), x0 -> response(x0)));
    }

    static AssistantStepResponse response(Assistant.Step m) {
        if (m == null) return null;
        return new AssistantStepResponse(
                m.step(),
                m.kind(),
                m.tool(),
                m.argument(),
                m.outcome(),
                Convert.list(m.results(), x0 -> response(x0)),
                m.flags(),
                m.latencyMs());
    }
}
