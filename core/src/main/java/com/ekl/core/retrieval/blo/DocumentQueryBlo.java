// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 생성 없이 고른 결과만
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
// [S090] 2026-12-30 세션은 Service가 넘김(재확인용 SessionCheck), 시작은 질문 확인(open)과 시작(start)으로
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
import com.ekl.core.retrieval.DocumentQuery.Trace;

/**
 * One question runs as short locked transactions with every model call between them (S069):
 * {@link #start} (tx) → {@link #understand} (embedding, morphemes) → {@link #retrieve} (tx) → {@link #rerank} →
 * {@link #select} (tx) → {@link #generate} → {@link #finish} (tx). A transaction holds the organization's shared query
 * lock and a connection only for its own SQL, never while a model answers.
 */
public interface DocumentQueryBlo {
    /**
     * The state of one question between its phases. Only this package reads it; a phase does nothing once an early
     * response (no pipeline, no evidence, permission changed) is set.
     */
    final class Flow {
        final UUID id = UUID.randomUUID();
        final long started = System.nanoTime();
        final Trace trace = new Trace();
        SessionContext session;
        Pipeline pipeline;
        UUID issueId;
        String question;
        int topK;
        String vector;
        String keywords;
        SearchFilter filter;
        List<Hit> retrieved = List.of();
        List<Hit> reranked;
        boolean allFiltered;
        String config;
        Response early;

        public Flow() {
        }
    }

    /** Checks the question (400) before the session or any lock. */
    Flow open(Request request);

    /**
     * The linked issue and the active pipeline (tx). The Service takes the organization's query lock and the session
     * first, in that order.
     */
    void start(Flow flow, SessionContext session);

    /** Question vector and keywords from the embedding and morpheme models (no tx, lock or connection). */
    void understand(Flow flow);

    /**
     * Permission filter, search and graph candidates, then the per-hit check before any text goes to the reranker (tx).
     * Run again after {@link #select} reports a policy change.
     */
    void retrieve(Flow flow, SessionCheck recheck);

    /** Orders the candidates with the rerank model (no tx, lock or connection). */
    void rerank(Flow flow);

    /**
     * Picks the context and checks permissions again (tx). Returns null, without an answer, when the organization's
     * policy epoch moved since {@link #retrieve} and {@code retry} is true: the caller searches once more with the new
     * permissions. Without a retry the per-hit check decides alone.
     */
    com.ekl.core.retrieval.DocumentQuery.Prepared select(Flow flow, boolean retry, SessionCheck recheck);

    /** Generation phase: calls the model with no transaction, lock or connection held. Null when nothing is sent. */
    com.ekl.core.retrieval.DocumentQuery.Generation generate(com.ekl.core.retrieval.DocumentQuery.Prepared prepared);

    /** Finishing phase, in a new locked transaction: permissions checked again, output checked, request recorded. */
    Response finish(com.ekl.core.retrieval.DocumentQuery.Prepared prepared,
                    com.ekl.core.retrieval.DocumentQuery.Generation generation, SessionCheck recheck);

    /**
     * Prompt injection evaluation: generates a real answer from the given hits and applies the same output checks a
     * user's answer passes (links, citations, no evidence). No lock, no request record.
     */
    com.ekl.core.retrieval.DocumentQuery.Probe probeGeneration(Pipeline pipeline, String question, List<Hit> hits);

    /**
     * [S076] The VOC assistant's search tool, after {@link #retrieve} and {@link #rerank} (tx): the chosen hits once
     * permissions are checked again, with no generation and no request record. Empty when nothing was found; null
     * when the runner's session or a hit's permission changed since the search, so the assistant stops.
     */
    List<com.ekl.core.retrieval.DocumentQuery.Found> found(Flow flow, SessionCheck recheck);

    /**
     * [S083] The VOC assistant's follow_relation tool (tx): resources the knowledge graph links to one the runner can
     * read, under the same search filter, each with the walk that reached it. Empty when there is none; null when the
     * runner's session or a result's permission changed, so the assistant stops.
     */
    List<com.ekl.core.retrieval.DocumentQuery.Found> related(SessionContext session, java.util.UUID resource,
                                                             String title, int limit, SessionCheck recheck);

    /** Retrieval and ordering only, for the release gate (no lock, no generation, no request record). */
    com.ekl.core.retrieval.DocumentQuery.Ranked rankForEvaluation(SessionContext subject, Pipeline pipeline,
            String question, int topK);
}
