// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
package com.ekl.core.ai;

import java.util.List;

/**
 * Entity and relation extraction (ontology issue-graph-v1) served by the AI service. Core sends only the text of a
 * published, indexed source and stores the result against that source, so the graph never widens who can see what.
 */
public interface GraphExtractionPort {
    String ONTOLOGY_VERSION = "issue-graph-v1";

    ExtractedGraph extract(String text);

    record Entity(String type, String name) {
    }

    /** Indexes into the entity list. */
    record Relation(int from, int to, String type) {
    }

    record ExtractedGraph(String mode, List<Entity> entities, List<Relation> relations) {
    }
}
