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
// [S090] 2026-12-30 질의 BLO를 단계별로 나눔(후보 찾기·문맥 고르기·마무리·모델 호출·공통 계산), 동작 같음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S108] 2027-01-01 flow 분리·Service 경계 트랜잭션에 맞춤
package com.ekl.core.retrieval.blo;

import com.ekl.core.retrieval.DocumentQueryState;
import java.util.ArrayList;
import java.util.List;

import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.KeywordQuery;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import com.ekl.framework.exception.BadRequestException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.ekl.core.retrieval.QueryRules.*;

/** Phase 1 and 2 of a question: start (tx) and the permission-filtered search with graph candidates (tx). */
@Component
class QueryCandidatesImpl implements QueryCandidates {
    private final AuthorizationBlo authorization;
    private final DocumentQueryDao dao;
    private final CommandBlo commands;
    private final QueryChecks checks;
    private final int graphDepth;

    QueryCandidatesImpl(AuthorizationBlo authorization, DocumentQueryDao dao, CommandBlo commands, QueryChecks checks,
                    @Value("${ekl.retrieval.graph-depth:1}") int graphDepth) {
        if (graphDepth < -1 || graphDepth > 2) throw new IllegalArgumentException("ekl.retrieval.graph-depth must be -1..2");
        this.authorization = authorization;
        this.dao = dao;
        this.commands = commands;
        this.checks = checks;
        this.graphDepth = graphDepth;
    }

    /** The question and its size, checked before anything else (400). */
    @Override
    public DocumentQueryState open(Request request) {
        var state = new DocumentQueryState();
        String question = request.question() == null ? "" : request.question().strip();
        int topK = request.topK() == null ? 5 : request.topK();
        if (question.isBlank() || question.length() > 1000 || question.indexOf(0) >= 0 || topK < 1 || topK > 8) {
            throw new BadRequestException();
        }
        state.setQuestion(question);
        state.setTopK(topK);
        state.setIssueId(request.issueId());
        return state;
    }

    /** The linked issue must be readable; reads the active pipeline. The Service took the lock and the session. */
    @Override
    public void start(DocumentQueryState state, SessionContext session) {
        state.setSession(session);
        if (state.issueId() != null) {
            var read = authorization.checkRead(state.session(), state.issueId(), "ISSUE");
            if (!read.allowed() || read.emergency()) {
                throw new NotFoundException();
            }
        }
        state.setPipeline(dao.pipeline(state.session().organizationId()).orElse(null));
        if (state.pipeline() == null) state.setEarly(response(state.id(), "AI_UNAVAILABLE", "MODEL_ERROR"));
    }

    @Override
    public void retrieve(DocumentQueryState state, SessionCheck recheck) {
        if (state.early() != null) return;
        commands.lockOrganizationForQuery(state.session().organizationId());
        var pipeline = dao.pipeline(state.session().organizationId()).orElse(null);
        if (pipeline == null) {
            state.setEarly(response(state.id(), "AI_UNAVAILABLE", "MODEL_ERROR"));
            return;
        }
        // Another pipeline was activated after the question was embedded: its index cannot be searched with the old
        // vector or morphemes, so this question runs keyword-only on the new index (degraded).
        if (!java.util.Objects.equals(pipeline.model(), state.pipeline().model())) state.setVector(null);
        if (pipeline.kiwi() != state.pipeline().kiwi()) state.setKeywords(KeywordQuery.of(state.question()));
        state.setPipeline(pipeline);
        // Core computes the readable ACL ids, clearance and scope values once; the search SQL compares policy
        // columns with them (ADR15). An empty filter means nothing is searchable and no SQL runs.
        var filter = authorization.searchFilter(state.session());
        state.setFilter(filter);
        state.trace().filter(filter.searchAclIds().size());
        state.trace().stage("filter");
        var retrieved = filter.isEmpty() ? List.<Hit>of()
                : dao.search(filter, state.keywords(), pipeline, state.vector(), 20);
        state.trace().stage("search");
        retrieved = withGraph(false, filter, pipeline, state.keywords(), retrieved);
        state.trace().stage("graph");
        state.setRetrieved(retrieved);
        state.setAllFiltered(filter.isEmpty() || (retrieved.isEmpty() && dao.eligible(filter).isEmpty()));
        state.setConfig(state.vector() == null ? "FTS" : "HYBRID_RULE");
        state.setReranked(null);
        if (retrieved.isEmpty()) {
            state.setEarly(response(state.id(), "NO_EVIDENCE", "NO_EVIDENCE"));
        } else if (!checks.stillAllowed(recheck, state.session(), retrieved)) {
            // Checked right before any chunk text leaves Core for the reranker.
            state.setEarly(response(state.id(), "DENIED", "ACL_CHANGED"));
        }
    }

    /**
     * GraphRAG: adds resources linked to the search hits through the knowledge graph, after the search and before
     * rerank, so the reranker decides whether they belong in the context. The graph query uses the same filter as
     * the search; a candidate also passes the same per-hit checks as every other one before any text leaves Core.
     * A graph depth of -1 turns the graph off (evaluation baseline).
     */
    @Override
    public List<Hit> withGraph(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
                                List<Hit> retrieved) {
        if (graphDepth < 0 || retrieved.isEmpty()) return retrieved;
        var seeds = retrieved.stream().map(Hit::revision).distinct().toList();
        var neighbors = dao.graphNeighbors(pipelineIndex, filter, pipeline, seeds, keywords, graphDepth, GRAPH_LIMIT);
        if (neighbors.isEmpty()) return retrieved;
        var chunks = retrieved.stream().map(Hit::chunk).collect(java.util.stream.Collectors.toSet());
        var merged = new ArrayList<>(retrieved);
        neighbors.stream().filter(hit -> chunks.add(hit.chunk())).forEach(merged::add);
        return List.copyOf(merged);
    }
}
