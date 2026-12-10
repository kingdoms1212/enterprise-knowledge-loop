// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
package com.ekl.core.job.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;
import com.ekl.core.job.blo.GraphExtractionBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Like vector backfill: read and store are short transactions, the model call holds no connection. */
@Service
class GraphExtractionServiceImpl implements GraphExtractionService {
    private final GraphExtractionBlo graphs;

    GraphExtractionServiceImpl(GraphExtractionBlo graphs) {
        this.graphs = graphs;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<GraphExtractionJob> next(List<UUID> skipped) {
        return graphs.next(skipped);
    }

    @Override
    public ExtractedGraph extract(GraphExtractionJob job) {
        return graphs.extract(job);
    }

    @Override
    @Transactional
    public boolean complete(GraphExtractionJob job, ExtractedGraph graph) {
        return graphs.complete(job, graph);
    }
}
