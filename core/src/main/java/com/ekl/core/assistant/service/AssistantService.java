// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미
package com.ekl.core.assistant.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.assistant.Assistant;

public interface AssistantService {
    /** Runs the assistant on an issue to the end (at most six steps) and returns the run with its proposal. */
    Assistant.Run run(RequestActor actor, UUID issueId);

    Assistant.Runs runs(RequestActor actor, UUID issueId);

    Assistant.Decided approve(RequestActor actor, UUID proposalId, Assistant.Approve input);

    Assistant.Decided reject(RequestActor actor, UUID proposalId, Assistant.Reject input);
}
