// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
// [S108] 2027-01-01 모델 호출은 flow로(GraphExtractionFlow), 모델 답 검사는 저장 단계(complete)에서
package com.ekl.core.job.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;

public interface GraphExtractionService {
    Optional<GraphExtractionJob> next(List<UUID> skipped);

    /** Checks the model's graph again (types, names, indexes) and stores it; an invalid graph stores nothing. */
    boolean complete(GraphExtractionJob job, ExtractedGraph graph);
}
