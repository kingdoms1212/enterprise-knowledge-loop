// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.feedback.dao;

import java.util.Optional;
import java.util.UUID;

public interface FeedbackDao {
    /** True when the query was asked by this person in this organization. */
    boolean ownRequest(UUID organization, UUID request, UUID actor);

    /** Locks the author's feedback rows for the target and returns an existing one. */
    Optional<UUID> existing(UUID author, Row row);

    UUID insert(UUID author, Row row);

    /** targetKind is null for NEEDS_IMPROVEMENT on published knowledge (V17 comment). */
    record Row(String targetKind, UUID ragRequestId, UUID issueId, UUID knowledgeVersionId, String rating,
               String reasonCode, String reason) {
    }
}
