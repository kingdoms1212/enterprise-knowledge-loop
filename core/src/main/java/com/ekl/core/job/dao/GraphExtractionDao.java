// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
package com.ekl.core.job.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;

public interface GraphExtractionDao {
    Optional<GraphExtractionJob> next(List<UUID> skipped, int maxText);

    /** Stores the graph for the revision; false when the revision was replaced or already extracted meanwhile. */
    boolean store(GraphExtractionJob job, ExtractedGraph graph);

    /** Closes relations whose source revision was replaced, so search stops following them. */
    int closeReplaced();
}
