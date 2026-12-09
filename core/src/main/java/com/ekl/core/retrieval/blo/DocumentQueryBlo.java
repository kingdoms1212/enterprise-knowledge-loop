// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
package com.ekl.core.retrieval.blo;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;

public interface DocumentQueryBlo {
    Response query(RequestActor actor, Request request);

    /** Retrieval and ordering only, for the release gate (no lock, no generation, no request record). */
    com.ekl.core.retrieval.DocumentQuery.Ranked rankForEvaluation(com.ekl.common.auth.SessionContext subject,
            com.ekl.core.retrieval.DocumentQuery.Pipeline pipeline, String question, int topK);
}
