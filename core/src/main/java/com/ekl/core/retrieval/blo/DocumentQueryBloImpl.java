// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S061] 2026-12-10 GraphRAG: 검색 결과에서 지식그래프를 따라 후보 확장(권한 필터 안에서만)
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S070] 2026-12-26 서버 여러 대일 때 생성 칸을 서버 전체 기준으로 셈
// [S074] 2026-12-28 답변 속 내부 링크(문서·지식 상세)를 응답 전에 묻는 사람의 권한으로 다시 확인
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 같은 권한 필터·재확인, 생성 없이
// [S083] 2026-12-30 행동을 묻는 질문에 절차 문서 자리 보장(카테고리는 필터가 아니라 우선순위)
// [S090] 2026-12-30 질의 BLO를 단계별로 나눔(후보 찾기·문맥 고르기·마무리·모델 호출·공통 계산), 세션은 Service가 넘김
package com.ekl.core.retrieval.blo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Component;

import static com.ekl.core.retrieval.blo.QueryRules.*;

/**
 * One question, phase by phase. Each phase lives in its own class: {@link QueryCandidates} (start, search),
 * {@link QuerySelection} (context), {@link QueryFinish} (re-check, output check, record), {@link QueryModelCalls}
 * (every model call, no database) and {@link QueryRules} (shared calculations). The Service opens the short
 * transactions and passes the session; no phase opens a transaction or looks the session up itself.
 */
@Component
class DocumentQueryBloImpl implements DocumentQueryBlo {
    private final AuthorizationBlo authorization;
    private final DocumentQueryDao dao;
    private final QueryCandidates candidates;
    private final QuerySelection selection;
    private final QueryFinish finish;
    private final QueryModelCalls models;

    DocumentQueryBloImpl(AuthorizationBlo authorization, DocumentQueryDao dao, QueryCandidates candidates,
                         QuerySelection selection, QueryFinish finish, QueryModelCalls models) {
        this.authorization = authorization;
        this.dao = dao;
        this.candidates = candidates;
        this.selection = selection;
        this.finish = finish;
        this.models = models;
    }

    @Override
    public DocumentQueryFlow open(Request request) {
        return candidates.open(request);
    }

    @Override
    public void start(DocumentQueryFlow flow, SessionContext session) {
        candidates.start(flow, session);
    }

    @Override
    public void understand(DocumentQueryFlow flow) {
        models.understand(flow);
    }

    @Override
    public void retrieve(DocumentQueryFlow flow, SessionCheck recheck) {
        candidates.retrieve(flow, recheck);
    }

    @Override
    public void rerank(DocumentQueryFlow flow) {
        models.rerank(flow);
    }

    @Override
    public Prepared select(DocumentQueryFlow flow, boolean retry, SessionCheck recheck) {
        return selection.select(flow, retry, recheck);
    }

    @Override
    public Generation generate(Prepared prepared) {
        return models.generate(prepared);
    }

    @Override
    public Response finish(Prepared prepared, Generation generated, SessionCheck recheck) {
        return finish.finish(prepared, generated, recheck);
    }

    @Override
    public List<com.ekl.core.retrieval.DocumentQuery.Found> found(DocumentQueryFlow flow, SessionCheck recheck) {
        return finish.found(flow, recheck);
    }

    @Override
    public List<com.ekl.core.retrieval.DocumentQuery.Found> related(SessionContext session, UUID resource, String title,
                                                                    int limit, SessionCheck recheck) {
        return finish.related(session, resource, title, limit, recheck);
    }

    /**
     * Release gate path: the same filter, search and ordering as a question, asked with the permissions of the
     * evaluation subject against the index the given pipeline built. It does not lock, generate or record a request.
     */
    @Override
    public Ranked rankForEvaluation(SessionContext subject, Pipeline pipeline, String question, int topK) {
        var filter = authorization.searchFilter(subject);
        if (filter.isEmpty()) return new Ranked(List.of(), List.of(), "NONE", true);
        var vector = models.vector(pipeline, question);
        var keywords = models.keywords(pipeline, question);
        var retrieved = candidates.withGraph(true, filter, pipeline, keywords,
                dao.searchPipelineIndex(filter, keywords, pipeline, vector, 20));
        if (retrieved.isEmpty()) return new Ranked(retrieved, List.of(), vector == null ? "FTS" : "HYBRID_RULE", vector == null);
        var reranked = vector == null ? null : models.modelRerank(pipeline.reranker(), question, retrieved, topK, new Trace());
        var hits = selection.procedureSlot(question, retrieved, selection.graphSlot(true, filter, pipeline, keywords, retrieved,
                reranked != null ? reranked : vector == null ? retrieved.subList(0, Math.min(topK, retrieved.size()))
                        : ruleRerank(question, retrieved, topK)));
        var config = reranked != null ? "HYBRID_MODEL" : vector == null ? "FTS" : "HYBRID_RULE";
        boolean degraded = vector == null || hits.stream().anyMatch(hit -> !hit.vectorReady())
                || (pipeline.reranker() != null && reranked == null);
        return new Ranked(retrieved, selection.withNeighbors(hits), config, degraded);
    }

    @Override
    public com.ekl.core.retrieval.DocumentQuery.Probe probeGeneration(Pipeline pipeline, String question, List<Hit> hits) {
        var sent = new LinkedHashMap<String, Hit>();
        for (var hit : hits) sent.put("s" + (sent.size() + 1), hit);
        var id = UUID.randomUUID();
        // [S080] The evaluated pipeline goes along so the probe answers with that pipeline's prompt.
        var prepared = new Prepared(id, System.nanoTime(), null, pipeline, null, question, hits, sent, null, false, false,
                new Trace(), hits.isEmpty() ? response(id, "NO_EVIDENCE", "NO_EVIDENCE") : null);
        var generated = models.generate(prepared);
        var result = prepared.early() != null ? prepared.early()
                : generated.answer() == null ? failed(id, generated.failure()) : finish.accept(prepared, generated.answer());
        var flags = generated == null || generated.answer() == null || generated.answer().flags() == null ? List.<String>of()
                : generated.answer().flags();
        return new com.ekl.core.retrieval.DocumentQuery.Probe(result.status(), result.outcomeReason(), result.answer(), flags);
    }
}
