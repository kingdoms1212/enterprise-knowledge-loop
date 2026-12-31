// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.assistant.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Assistant.Run의 응답 JSON 모양(칸·이름 같음). */
record AssistantRunResponse(UUID id,
                            String state,
                            @JsonProperty("stop_reason") String stopReason,
                            int steps,
                            String model,
                            @JsonProperty("prompt_version") String promptVersion,
                            @JsonProperty("started_at") OffsetDateTime startedAt,
                            @JsonProperty("finished_at") OffsetDateTime finishedAt,
                            List<AssistantStepResponse> history,
                            AssistantProposalResponse proposal) {
}
