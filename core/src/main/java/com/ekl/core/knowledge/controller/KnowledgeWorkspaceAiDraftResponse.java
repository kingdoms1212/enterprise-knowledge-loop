// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.knowledge.controller;

/** KnowledgeWorkspace.AiDraft의 응답 JSON 모양(칸·이름 같음). */
record KnowledgeWorkspaceAiDraftResponse(@com.fasterxml.jackson.annotation.JsonProperty("drafted_by") String draftedBy,
                                         String status,
                                         String model,
                                         String prompt,
                                         String title,
                                         String body,
                                         @com.fasterxml.jackson.annotation.JsonProperty("error_code") String errorCode,
                                         boolean edited,
                                         java.time.OffsetDateTime createdAt) {
}
