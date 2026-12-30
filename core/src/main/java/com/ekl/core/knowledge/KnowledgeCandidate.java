// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 지식 후보(casework.knowledge_candidates) 한 줄
package com.ekl.core.knowledge;

import java.util.UUID;

/** A signal that some closed issues or a published version should become (better) knowledge. */
public record KnowledgeCandidate(UUID id, String signal, UUID departmentId, String status, long rowVersion) {
}
