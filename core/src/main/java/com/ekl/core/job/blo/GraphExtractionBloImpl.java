// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
// [S108] 2027-01-01 모델 호출은 flow로(GraphExtractionFlow), 모델 답 검사는 저장 단계(complete)에서
package com.ekl.core.job.blo;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.core.ai.GraphExtractionPort;
import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;
import com.ekl.core.job.dao.GraphExtractionDao;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class GraphExtractionBloImpl implements GraphExtractionBlo {
    static final int MAX_TEXT = 12_000;
    private static final Set<String> ENTITY_TYPES = Set.of("PRODUCT", "SYMPTOM", "CAUSE", "ACTION");
    private static final Set<String> RELATION_TYPES = Set.of("CAUSED_BY", "RESOLVED_BY", "AFFECTS");
    private final GraphExtractionDao dao;
    private final ObjectProvider<GraphExtractionPort> port;

    GraphExtractionBloImpl(GraphExtractionDao dao, ObjectProvider<GraphExtractionPort> port) {
        this.dao = dao;
        this.port = port;
    }

    @Override
    public Optional<GraphExtractionJob> next(List<UUID> skipped) {
        return port.getIfAvailable() == null ? Optional.empty() : dao.next(skipped, MAX_TEXT);
    }

    @Override
    public boolean complete(GraphExtractionJob job, ExtractedGraph graph) {
        // Core does not trust the model's output: types, names and indexes are checked again before storing.
        boolean valid = graph.entities().stream().allMatch(entity -> ENTITY_TYPES.contains(entity.type())
                && entity.name() != null && !entity.name().isBlank() && entity.name().strip().length() <= 80)
                && graph.relations().stream().allMatch(relation -> RELATION_TYPES.contains(relation.type())
                && relation.from() >= 0 && relation.to() >= 0 && relation.from() < graph.entities().size()
                && relation.to() < graph.entities().size())
                && ("DUMMY".equals(graph.mode()) || "MODEL".equals(graph.mode()));
        if (!valid) throw new IllegalStateException("AI_INVALID_RESPONSE");
        boolean stored = dao.store(job, graph);
        dao.closeReplaced();
        return stored;
    }
}
