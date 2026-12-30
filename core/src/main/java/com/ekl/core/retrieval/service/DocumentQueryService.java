// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
package com.ekl.core.retrieval.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;

public interface DocumentQueryService {
    Response query(RequestActor actor, Request request);

    /**
     * [S076] Search for the VOC assistant as the runner: the same permission filter, question limit and checks as a
     * question, without generation. Null when permissions changed during the search.
     */
    java.util.List<com.ekl.core.retrieval.DocumentQuery.Found> searchForAssistant(RequestActor actor, String question,
                                                                                  int limit);

    /** [S083] The assistant's follow_relation tool as the runner, counted against the same question limit. */
    java.util.List<com.ekl.core.retrieval.DocumentQuery.Found> relatedForAssistant(RequestActor actor,
                                                                                   java.util.UUID resource, String title,
                                                                                   int limit);
}
