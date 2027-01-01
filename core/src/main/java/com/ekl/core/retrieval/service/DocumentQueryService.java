// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
// [S090] 2026-12-30 도우미 검색 통로는 AssistantService가 질의 BLO 단계로 직접 조합(Service끼리 부르지 않음)
// [S108] 2027-01-01 질의의 DB 단계만(단계마다 짧은 트랜잭션), 순서와 모델 호출은 DocumentQueryFlow
package com.ekl.core.retrieval.service;

import java.util.List;
import java.util.UUID;

import com.ekl.core.retrieval.DocumentQuery.Found;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQueryState;
import com.ekl.framework.session.RequestActor;

/**
 * The database phases of one question, each its own short transaction that takes the organization's shared query lock
 * and a connection only for its own SQL (S069). The flow (DocumentQueryFlow) runs them in order with every model call
 * between them, so no model answers while a transaction, lock or connection is held.
 */
public interface DocumentQueryService {
    /** Checks the question (400), takes the query lock with the request's session, reads the pipeline. */
    DocumentQueryState start(RequestActor actor, Request request);

    /** Permission filter, search and graph candidates, then the per-hit check before any text goes to the reranker. */
    void retrieve(RequestActor actor, DocumentQueryState state);

    /**
     * Picks the context and checks permissions again. Null when the policy epoch moved since {@link #retrieve} and
     * {@code retry} is true: the flow searches once more with the new permissions.
     */
    Prepared select(RequestActor actor, DocumentQueryState state, boolean retry);

    /** Permissions checked again, output checked, request recorded. */
    Response finish(RequestActor actor, Prepared prepared, Generation generated);

    /** [S076] The VOC assistant's search tool after retrieve and rerank: the chosen hits, checked again. */
    List<Found> found(RequestActor actor, DocumentQueryState state);

    /** [S083] The VOC assistant's follow_relation tool. */
    List<Found> related(RequestActor actor, UUID resource, String title, int limit);
}
