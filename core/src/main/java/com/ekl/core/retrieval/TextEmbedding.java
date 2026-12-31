// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval;

import java.util.List;

import com.ekl.core.ai.AiCallFailure;

public interface TextEmbedding {
    /** The question vector, or null when the model cannot be reached (search then runs keyword only, degraded). */
    String query(EmbeddingModel model, String question);

    /** Vectors for chunk texts in the same order. Throws {@link AiCallFailure} so an index job can retry later. */
    List<String> documents(EmbeddingModel model, List<String> texts);
}
