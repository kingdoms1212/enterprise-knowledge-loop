// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 질의의 DB 단계(Service, 짧은 트랜잭션)와 그 사이 모델 호출(트랜잭션 밖)
package com.ekl.core.retrieval.flow;

import java.util.List;

import com.ekl.core.retrieval.DocumentQuery.Found;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.framework.session.RequestActor;

/** One question: no transaction here; each database phase is its own DocumentQueryService call. */
public interface DocumentQueryFlow {
    /**
     * Four short transactions with every model call between them. Permissions are checked again before any text goes
     * to the answer model and before the answer is returned; when the policy epoch moved between search and selection
     * the question is searched once more with the new permissions.
     */
    Response query(RequestActor actor, Request request);

    /** [S076] The VOC assistant's search tool: the same phases up to the rerank, no answer and no request record. */
    List<Found> search(RequestActor actor, Request request);
}
