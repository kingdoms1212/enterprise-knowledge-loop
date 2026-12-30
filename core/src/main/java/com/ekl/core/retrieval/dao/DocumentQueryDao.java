// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S083] 2026-12-30 행동을 묻는 질문에 절차 문서 자리 보장(카테고리는 필터가 아니라 우선순위)
package com.ekl.core.retrieval.dao;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;

public interface DocumentQueryDao {
    Optional<Pipeline> pipeline(UUID organization);
    List<UUID> indexed(UUID organization, String type);
    /** Hybrid search over the indexed resources the filter allows (one SQL statement). */
    List<Hit> search(SearchFilter filter, String keywords, Pipeline pipeline, String vector, int limit);
    /**
     * The same search over the index the given pipeline built, active or not (release gate evaluation). Nothing a
     * user asks goes through this path.
     */
    List<Hit> searchPipelineIndex(SearchFilter filter, String keywords, Pipeline pipeline, String vector, int limit);
    /**
     * [S061] GraphRAG: resources the filter allows that share an entity with the seed revisions or reach one through
     * at most {@code depth} relations. Mentions and relations count only when their own source revision passes the
     * same filter, so the graph never leads to, or names anything from, a resource the subject cannot search.
     */
    /** [S083] The live index revisions of one resource that pass the search filter (empty when it cannot be read). */
    List<UUID> eligibleRevisions(SearchFilter filter, UUID resource);

    /** [S083] A chunk of the same index revision and ACL as a sent chunk, with its distance from it. */
    record Neighbor(UUID hit, UUID chunk, int ordinal, int distance, String text) {
    }

    /**
     * [S083] For each given chunk, the chunks of the same revision and ACL within {@code chars} characters of it,
     * nearest first (the chunk itself at distance 0).
     */
    List<Neighbor> neighbors(List<UUID> chunks, int chars);

    /** [S083] Category of each document version: the confirmed category of its document, else the AI suggestion. */
    java.util.Map<UUID, String> documentCategories(List<UUID> versions);

    List<Hit> graphNeighbors(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, List<UUID> seeds,
                             String keywords, int depth, int limit);
    /** A pipeline version as the query path uses it, active or not. */
    Optional<Pipeline> pipeline(UUID organization, UUID version);
    /** Indexed resources the filter allows, without ranking (equivalence checks and the ALL_FILTERED reason). */
    List<UUID> eligible(SearchFilter filter);
    /** Every resource of a type the filter allows, indexed or not (equivalence checks with per-resource evaluation). */
    List<UUID> permitted(SearchFilter filter, String type);
    boolean isCurrent(UUID organization, Hit hit);
    void record(SessionContext session, Pipeline pipeline, UUID issueId, byte[] questionHash, int latency,
                Response response, String auditReason, String retrievalConfig, List<Hit> retrieved,
                Map<String, Hit> context, Trace trace);
}
