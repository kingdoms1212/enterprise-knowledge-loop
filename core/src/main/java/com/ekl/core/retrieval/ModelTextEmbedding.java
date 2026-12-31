// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.RetrievalModelPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Turns text into pgvector literals with the pipeline's embedding model, wherever that model runs. */
@Component
class ModelTextEmbedding implements TextEmbedding {
    private static final int BATCH = 32;
    private final ObjectProvider<RetrievalModelPort> models;

    ModelTextEmbedding(ObjectProvider<RetrievalModelPort> models) {
        this.models = models;
    }

    /** The question vector, or null when the model cannot be reached (search then runs keyword only, degraded). */
    @Override
    public String query(EmbeddingModel model, String question) {
        if (model == null) return null;
        if (model.local()) return DevelopmentEmbedding.vector(question, model.dimensions());
        try {
            return documents(model, List.of(question)).getFirst();
        } catch (AiCallFailure failure) {
            return null;
        }
    }

    /** Vectors for chunk texts in the same order. Throws {@link AiCallFailure} so an index job can retry later. */
    @Override
    public List<String> documents(EmbeddingModel model, List<String> texts) {
        if (model.local()) {
            var vectors = texts.stream().map(text -> DevelopmentEmbedding.vector(text, model.dimensions())).toList();
            if (vectors.contains(null)) throw new IllegalStateException("no token to hash");
            return vectors;
        }
        var port = models.getIfAvailable();
        if (port == null) throw new IllegalStateException("AI service is not configured");
        var literals = new ArrayList<String>(texts.size());
        for (int start = 0; start < texts.size(); start += BATCH) {
            var batch = texts.subList(start, Math.min(start + BATCH, texts.size()));
            var vectors = port.embed(model.name(), model.dimensions(), batch);
            for (var vector : vectors) literals.add(literal(vector));
        }
        return literals;
    }

    static String literal(float[] vector) {
        var text = new StringBuilder(vector.length * 10).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) text.append(',');
            text.append(String.format(Locale.ROOT, "%.7g", vector[i]));
        }
        return text.append(']').toString();
    }
}
