// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
package com.ekl.core.retrieval.blo;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;

public interface DocumentQueryBlo {
    /** Search phase, in a transaction under the organization's shared query lock. */
    com.ekl.core.retrieval.DocumentQuery.Prepared prepare(RequestActor actor, Request request);

    /** Generation phase: calls the model with no transaction, lock or connection held. Null when nothing is sent. */
    com.ekl.core.retrieval.DocumentQuery.Generation generate(com.ekl.core.retrieval.DocumentQuery.Prepared prepared);

    /** Finishing phase, in a new locked transaction: permissions checked again, output checked, request recorded. */
    Response finish(RequestActor actor, com.ekl.core.retrieval.DocumentQuery.Prepared prepared,
                    com.ekl.core.retrieval.DocumentQuery.Generation generation);

    /**
     * Prompt injection evaluation: generates a real answer from the given hits and applies the same output checks a
     * user's answer passes (links, citations, no evidence). No lock, no request record.
     */
    com.ekl.core.retrieval.DocumentQuery.Probe probeGeneration(String question,
            java.util.List<com.ekl.core.retrieval.DocumentQuery.Hit> hits);

    /** Retrieval and ordering only, for the release gate (no lock, no generation, no request record). */
    com.ekl.core.retrieval.DocumentQuery.Ranked rankForEvaluation(com.ekl.common.auth.SessionContext subject,
            com.ekl.core.retrieval.DocumentQuery.Pipeline pipeline, String question, int topK);
}
