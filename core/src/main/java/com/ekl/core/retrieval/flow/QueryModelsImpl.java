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
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S108] 2027-01-01 BLO 패키지의 QueryModelCalls를 flow 패키지 QueryModels로: 모델 호출은 flow가 직접(트랜잭션 밖)
package com.ekl.core.retrieval.flow;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.GenerationPort;
import com.ekl.core.ai.RetrievalModelPort;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.core.retrieval.DocumentQueryState;
import com.ekl.core.retrieval.KeywordQuery;
import com.ekl.core.retrieval.TextEmbedding;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.ekl.core.retrieval.QueryRules.*;

/**
 * Every model call of a question: embedding and morphemes, rerank, answer. None of them touches the database, and the
 * flow calls them between the Service's short transactions, with no transaction, lock or connection open (S056, S069).
 */
@Component
class QueryModelsImpl implements QueryModels {
    private final ObjectProvider<GenerationPort> generation;
    private final ObjectProvider<RetrievalModelPort> retrievalModels;
    private final TextEmbedding embedding;
    private final boolean graphLink;
    private final boolean graphPathInContext;
    private final String answerPrompt;
    private final com.ekl.framework.cluster.ClusterPermits permits;
    private final com.ekl.framework.cluster.ClusterSettings cluster;

    QueryModelsImpl(ObjectProvider<GenerationPort> generation, ObjectProvider<RetrievalModelPort> retrievalModels,
                    TextEmbedding embedding, @Value("${ekl.retrieval.graph-link:false}") boolean graphLink,
                    @Value("${ekl.retrieval.graph-path-in-context:true}") boolean graphPathInContext,
                    @Value("${ekl.retrieval.answer-prompt:}") String answerPrompt,
                    com.ekl.framework.cluster.ClusterPermits permits,
                    com.ekl.framework.cluster.ClusterSettings cluster) {
        this.generation = generation;
        this.retrievalModels = retrievalModels;
        this.embedding = embedding;
        this.graphLink = graphLink;
        this.graphPathInContext = graphPathInContext;
        this.permits = permits;
        this.cluster = cluster;
        // [S080] Evaluation only: answers every question with this prompt instead of the active pipeline's. A prompt
        // reaches users through a pipeline version that passed the release gate; this setting is for comparing a new
        // prompt on the same index before registering one, and the server says so when it starts.
        this.answerPrompt = answerPrompt == null ? "" : answerPrompt.strip();
        if (!this.answerPrompt.isEmpty()) {
            org.slf4j.LoggerFactory.getLogger(QueryModelsImpl.class)
                    .warn("ekl.retrieval.answer-prompt={} overrides the pipeline's answer prompt (evaluation only)",
                            this.answerPrompt);
        }
    }

    /** The question vector from the pipeline's embedding model (null: keyword-only search). */
    @Override
    public String vector(Pipeline pipeline, String question) {
        return embedding.query(pipeline.model(), question);
    }

    /**
     * The question vector comes from the same model the active pipeline indexed with; no vector means keyword-only
     * search, shown to the user as degraded. The embedding call alone can take up to 20 seconds, which is why it no
     * longer runs inside the search transaction.
     */
    @Override
    public void understand(DocumentQueryState state) {
        if (state.early() != null) return;
        state.trace().stage("start");
        state.setVector(vector(state.pipeline(), state.question()));
        state.setKeywords(keywords(state.pipeline(), state.question()));
        state.trace().stage("embed");
    }

    @Override
    public void rerank(DocumentQueryState state) {
        if (state.early() != null) return;
        state.setReranked(state.vector() == null ? null
                : modelRerank(state.pipeline().reranker(), state.question(), state.retrieved(), state.topK(), state.trace()));
        state.trace().stage("rerank");
    }

    /**
     * Runs between the selecting and the finishing transactions. The model call takes seconds to tens of seconds; holding the organization
     * lock meanwhile made every publish, permission change and index job wait for it, and holding a connection let a
     * handful of concurrent questions exhaust the pool. Nothing here reads or writes the database.
     */
    @Override
    public Generation generate(Prepared prepared) {
        if (prepared.early() != null) return null;
        var adapter = generation.getIfAvailable();
        if (adapter == null) return new Generation(null, "AI_UNAVAILABLE");
        var sourceMap = new LinkedHashMap<String, String>();
        prepared.sent().forEach((key, hit) -> sourceMap.put(key, hit.version().toString()));
        // [S070] With several Core servers the generation slots ("1 running, 8 waiting") are counted across all of
        // them here, before the AI service is called; one server leaves the count to the AI service as before.
        com.ekl.framework.cluster.ClusterPermits.Permit permit;
        try {
            permit = cluster.enabled() ? permits.acquire("generation", cluster.generation()) : () -> { };
        } catch (com.ekl.framework.cluster.ClusterBusyException busy) {
            prepared.trace().stage("generate");
            return new Generation(null, "AI_UNAVAILABLE");
        }
        try (permit) {
            var result = adapter.generate(prepared.question(), prepared.sent().values().stream().map(hit -> contextText(hit, graphPathInContext)).toList(),
                    sourceMap, TOKEN_BUDGET, promptFor(prepared.pipeline()));
            prepared.trace().generated(result.mode(), result.flags(), result.usage(), result.securityPolicy());
            return new Generation(result, null);
        } catch (AiCallFailure failure) {
            return new Generation(null, failure.getMessage());
        } finally {
            prepared.trace().stage("generate");
        }
    }

    /**
     * [S063] A pipeline that indexed chunks as Kiwi morphemes is searched with the question's morphemes. When the
     * analyzer is not reachable the particle-stripping query is used; it still matches most morpheme tokens by prefix.
     */
    @Override
    public String keywords(Pipeline pipeline, String question) {
        var port = pipeline.kiwi() ? retrievalModels.getIfAvailable() : null;
        if (port != null) {
            try {
                var keywords = KeywordQuery.ofTokens(port.tokenize(List.of(question)).tokens().get(0));
                if (keywords != null) return keywords;
            } catch (AiCallFailure failure) {
                // fall through to the rule-based query
            }
        }
        return KeywordQuery.of(question);
    }

    /**
     * Orders candidates with the pipeline's rerank model. Returns null when the pipeline has no reranker or the model
     * fails, and the caller uses the rule-based order instead (the answer is then marked degraded).
     */
    @Override
    public List<Hit> modelRerank(String model, String question, List<Hit> candidates, int limit, Trace trace) {
        var port = model == null ? null : retrievalModels.getIfAvailable();
        if (port == null) return null;
        List<Double> scores;
        try {
            scores = port.rerank(model, question, candidates.stream().map(this::rerankText).toList());
        } catch (AiCallFailure failure) {
            return null;
        }
        var score = new HashMap<UUID, Double>();
        for (int i = 0; i < candidates.size(); i++) score.put(candidates.get(i).chunk(), scores.get(i));
        var ordered = candidates.stream().sorted(Comparator.comparingDouble((Hit hit) -> score.get(hit.chunk()))
                .reversed().thenComparing(Comparator.comparingDouble(Hit::rank).reversed()).thenComparing(Hit::chunk))
                .toList();
        trace.reranked(ordered, score);
        return diversify(ordered, limit);
    }

    /**
     * [S062] A graph candidate is scored with the link that brought it ("연결: 결제 오류 기록 → PG 인증서 만료"), so the
     * reranker can see why a runbook that never repeats the question's words belongs to it. Only the reranker reads
     * this line; the LLM context and the records keep the chunk text alone.
     */
    private String rerankText(Hit hit) {
        return graphLink && hit.graphLink() != null ? "연결: " + hit.graphLink() + "\n" + hit.text() : hit.text();
    }

    /**
     * [S080] The text the model writes from. With graph-path-in-context on, a source found through the graph starts
     * with the walk that brought it ("연결: '결제 오류 기록'에 나온 결제 화면 E7731 → 원인 → PG 인증서 만료"), so the model
     * can tell that this runbook is the fix for the cause another source names. Every name in the line comes from
     * resources that passed the asker's search filter for this question (the same names the answer's evidence path
     * shows); the line goes inside the source, so the model reads it as data like the rest of the chunk.
     */
    private String promptFor(Pipeline pipeline) {
        if (!answerPrompt.isEmpty()) return answerPrompt;
        return pipeline == null || pipeline.prompt() == null || pipeline.prompt().isBlank() ? PROMPT_VERSION
                : pipeline.prompt();
    }
}
