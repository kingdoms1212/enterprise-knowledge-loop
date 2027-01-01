// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 생성 없이 고른 결과만
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
// [S090] 2026-12-30 세션은 Service가 넘김(재확인용 SessionCheck), 시작은 질문 확인(open)과 시작(start)으로
// [S108] 2027-01-01 모델 호출 단계(understand·rerank·generate)는 flow로, 평가용 검색은 DB 단계와 모델 단계로 나눔
package com.ekl.core.retrieval.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQueryState;

/**
 * The database phases of one question, each in its own short locked transaction opened by the Service (S069):
 * {@link #start} → (embedding, morphemes) → {@link #retrieve} → (rerank) → {@link #select} → (answer) →
 * {@link #finish}. The model calls between them are the flow's (DocumentQueryFlow, QueryModels); a transaction holds
 * the organization's shared query lock and a connection only for its own SQL, never while a model answers.
 */
public interface DocumentQueryBlo {

    /** Checks the question (400) before the session or any lock. */
    DocumentQueryState open(Request request);

    /**
     * The linked issue and the active pipeline (tx). The Service takes the organization's query lock and the session
     * first, in that order.
     */
    void start(DocumentQueryState state, SessionContext session);

    /**
     * Permission filter, search and graph candidates, then the per-hit check before any text goes to the reranker (tx).
     * Run again after {@link #select} reports a policy change.
     */
    void retrieve(DocumentQueryState state, SessionCheck recheck);

    /**
     * Picks the context and checks permissions again (tx). Returns null, without an answer, when the organization's
     * policy epoch moved since {@link #retrieve} and {@code retry} is true: the caller searches once more with the new
     * permissions. Without a retry the per-hit check decides alone.
     */
    com.ekl.core.retrieval.DocumentQuery.Prepared select(DocumentQueryState state, boolean retry, SessionCheck recheck);

    /** Finishing phase, in a new locked transaction: permissions checked again, output checked, request recorded. */
    Response finish(com.ekl.core.retrieval.DocumentQuery.Prepared prepared,
                    com.ekl.core.retrieval.DocumentQuery.Generation generation, SessionCheck recheck);

    /**
     * Prompt injection evaluation, before the answer model: the given hits as the sources a real answer is written from.
     * No lock, no request record.
     */
    com.ekl.core.retrieval.DocumentQuery.Prepared probePrepared(Pipeline pipeline, String question, List<Hit> hits);

    /**
     * Prompt injection evaluation, after the answer model: the same output checks a user's answer passes (links,
     * citations, no evidence). No reader, so no link is kept.
     */
    com.ekl.core.retrieval.DocumentQuery.Probe probeResult(com.ekl.core.retrieval.DocumentQuery.Prepared prepared,
                                                           com.ekl.core.retrieval.DocumentQuery.Generation generated);

    /**
     * [S076] The VOC assistant's search tool, after {@link #retrieve} and {@link #rerank} (tx): the chosen hits once
     * permissions are checked again, with no generation and no request record. Empty when nothing was found; null
     * when the runner's session or a hit's permission changed since the search, so the assistant stops.
     */
    List<com.ekl.core.retrieval.DocumentQuery.Found> found(DocumentQueryState state, SessionCheck recheck);

    /**
     * [S083] The VOC assistant's follow_relation tool (tx): resources the knowledge graph links to one the runner can
     * read, under the same search filter, each with the walk that reached it. Empty when there is none; null when the
     * runner's session or a result's permission changed, so the assistant stops.
     */
    List<com.ekl.core.retrieval.DocumentQuery.Found> related(SessionContext session, java.util.UUID resource,
                                                             String title, int limit, SessionCheck recheck);

    /** Release gate, first step: the evaluation subject's search filter (empty: the subject finds nothing). */
    SearchFilter evaluationFilter(SessionContext subject);

    /**
     * Release gate, after the question's vector and keywords: the same search and graph candidates as a question,
     * against the index the given pipeline built (no lock, no generation, no request record).
     */
    List<Hit> searchForEvaluation(SearchFilter filter, Pipeline pipeline, String vector, String keywords);

    /**
     * Release gate, after the rerank model ({@code reranked} null: no reranker or it failed): the same ordering, graph
     * and procedure slots and neighbours as a question.
     */
    com.ekl.core.retrieval.DocumentQuery.Ranked rankForEvaluation(SearchFilter filter, Pipeline pipeline,
            String question, int topK, String vector, String keywords, List<Hit> retrieved, List<Hit> reranked);
}
