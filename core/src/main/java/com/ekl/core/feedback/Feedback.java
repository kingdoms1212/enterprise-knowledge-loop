// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.feedback;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Feedback on AI output and published knowledge (ops.feedback). Feedback never becomes evaluation or training data by
 * itself; a person promotes it later (eval_item_sources, training_allowed).
 */
public final class Feedback {
    private Feedback() {
    }

    /**
     * target: ANSWER (own query answer), CLASSIFICATION (AI proposal of an issue), KNOWLEDGE_DRAFT (AI knowledge draft)
     * or KNOWLEDGE (published knowledge that needs improvement).
     */
    public record Submit(String target, @JsonProperty("rag_request_id") UUID ragRequestId,
                         @JsonProperty("issue_id") UUID issueId,
                         @JsonProperty("knowledge_version_id") UUID knowledgeVersionId, String rating,
                         @JsonProperty("reason_code") String reasonCode, String reason) {
    }

    /** recorded is false when the same person already left feedback on the same target; the first one is kept. */
    public record Result(@JsonProperty("feedback_id") UUID id, boolean recorded) {
    }
}
