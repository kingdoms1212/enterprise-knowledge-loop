// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.retrieval;

import java.util.UUID;

/**
 * The embedding model of a pipeline version. {@code ekl-dummy-hash-v1} is computed inside Core for fixtures and the
 * offline demo; {@code ollama} (bge-m3) is computed by the AI service through the LLM gateway. Vectors of different
 * models are never compared: search joins chunk_embeddings on this model id and its dimensions.
 */
public record EmbeddingModel(UUID id, String name, String runtime, int dimensions) {
    public static final String MODEL_RUNTIME = "ollama";
    public static final String RERANK_RUNTIME = "llama.cpp";

    public boolean local() {
        return DevelopmentEmbedding.RUNTIME.equals(runtime);
    }
}
