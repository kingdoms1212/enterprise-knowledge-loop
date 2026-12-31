// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.assistant.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Assistant.Proposal의 응답 JSON 모양(칸·이름 같음). */
record AssistantProposalResponse(UUID id,
                                 String kind,
                                 Map<String, Object> before,
                                 Map<String, Object> after,
                                 String reason,
                                 List<AssistantResultResponse> evidence,
                                 String state,
                                 @JsonProperty("decision_note") String decisionNote) {
}
