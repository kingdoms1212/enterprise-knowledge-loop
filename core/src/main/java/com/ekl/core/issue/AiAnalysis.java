// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: AI 분석 결과(casework.ai_analyses) 한 줄
package com.ekl.core.issue;

import java.util.UUID;

/** One AI result for an issue (classification, knowledge draft), kept even when the call failed. */
public record AiAnalysis(UUID id, UUID issueId, String task, String status, UUID requestId) {
}
