// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.ai;

import java.util.List;

/**
 * Embedding and rerank models served by the AI service. Core sends only text that already passed the ACL filter
 * and keeps every permission decision; a failure is reported as {@link AiCallFailure} and the caller falls back.
 */
public interface RetrievalModelPort {
    List<float[]> embed(String model, int dimensions, List<String> texts);

    /** One score per document, in the order given. A higher score is more relevant. */
    List<Double> rerank(String model, String query, List<String> documents);

    /**
     * [S063] Keyword tokens (Kiwi morphemes) for each text, in order: chunks when a pipeline indexes with Kiwi, and
     * the question when it searches that index. analyzer names the analyzer and its version ("kiwi-0.25.1").
     */
    Tokens tokenize(List<String> texts);

    record Tokens(String analyzer, List<String> tokens) {
    }
}
