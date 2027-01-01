// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 도우미 실행 반복(확인 → 모델 묻기 → 도구 → 기록), 단계마다 Service
package com.ekl.core.assistant.flow;

import java.util.UUID;

import com.ekl.core.assistant.Assistant;
import com.ekl.framework.session.RequestActor;

/** One assistant run: no transaction here; each database phase and each tool is its own Service call. */
public interface AssistantFlow {
    /** Runs the assistant on an issue to the end (at most six steps) and returns the run with its proposal. */
    Assistant.Run run(RequestActor actor, UUID issueId);
}
