// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.knowledge.controller;

import java.util.List;

/** KnowledgeWorkspace.Detail의 응답 JSON 모양(칸·이름 같음). */
record KnowledgeWorkspaceDetailResponse(KnowledgeWorkspaceRowResponse version,
                                        String body,
                                        long rowVersion,
                                        boolean canEdit,
                                        boolean canSubmit,
                                        KnowledgeReviewStepResponse approval,
                                        List<KnowledgeWorkspaceSourceResponse> sources,
                                        boolean canWithdraw,
                                        boolean canDistribute,
                                        @com.fasterxml.jackson.annotation.JsonProperty("ai_draft") KnowledgeWorkspaceAiDraftResponse aiDraft) {
}
