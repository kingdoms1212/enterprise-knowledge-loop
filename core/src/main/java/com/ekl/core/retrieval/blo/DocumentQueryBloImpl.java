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
package com.ekl.core.retrieval.blo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.service.CommandService;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.GenerationPort;
import com.ekl.core.ai.RetrievalModelPort;
import com.ekl.core.retrieval.DevelopmentEmbedding;
import com.ekl.core.retrieval.KeywordQuery;
import com.ekl.core.retrieval.OutputGuard;
import com.ekl.core.retrieval.TextEmbedding;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
class DocumentQueryBloImpl implements DocumentQueryBlo {
    private static final List<String> SOURCE_TYPES = List.of("DOCUMENT", "KNOWLEDGE_VERSION");
    private static final Set<String> MODES = Set.of("DUMMY", "MODEL");
    private static final String PROMPT_VERSION = "content-search-v1";
    private static final int TOKEN_BUDGET = 512;
    private final LoginService login;
    private final AuthorizationService authorization;
    private final DocumentQueryDao dao;
    private final CommandService commands;
    private final ObjectProvider<GenerationPort> generation;
    private final ObjectProvider<RetrievalModelPort> retrievalModels;
    private final TextEmbedding embedding;

    DocumentQueryBloImpl(LoginService login, AuthorizationService authorization, DocumentQueryDao dao, CommandService commands,
                         ObjectProvider<GenerationPort> generation, ObjectProvider<RetrievalModelPort> retrievalModels,
                         TextEmbedding embedding) {
        this.login = login;
        this.authorization = authorization;
        this.dao = dao;
        this.commands = commands;
        this.generation = generation;
        this.retrievalModels = retrievalModels;
        this.embedding = embedding;
    }

    @Override
    public Response query(RequestActor actor, Request request) {
        long started = System.nanoTime();
        var id = UUID.randomUUID();
        String question = request.question() == null ? "" : request.question().strip();
        int topK = request.topK() == null ? 5 : request.topK();
        if (question.isBlank() || question.length() > 1000 || question.indexOf(0) >= 0 || topK < 1 || topK > 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var entry = actor.context() != null ? actor.context() : login.current(actor);
        commands.lockOrganizationForQuery(entry.organizationId());
        var session = login.current(actor);
        if (request.issueId() != null) {
            var read = authorization.checkRead(session, request.issueId(), "ISSUE");
            if (!read.allowed() || read.emergency()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
        }

        var pipeline = dao.pipeline(session.organizationId()).orElse(null);
        if (pipeline == null) {
            return response(id, "AI_UNAVAILABLE", "MODEL_ERROR");
        }
        // Core computes the readable ACL ids, clearance and scope values once; the search SQL compares policy
        // columns with them (ADR15). An empty filter means nothing is searchable and no SQL runs.
        var trace = new Trace();
        var filter = authorization.searchFilter(session);
        trace.filter(filter.searchAclIds().size());
        trace.stage("filter");
        // The question vector comes from the same model the active pipeline indexed with; no vector means
        // keyword-only search, shown to the user as degraded.
        var vector = filter.isEmpty() ? null : embedding.query(pipeline.model(), question);
        trace.stage("embed");
        var retrieved = filter.isEmpty() ? List.<Hit>of()
                : dao.search(filter, KeywordQuery.of(question), pipeline, vector, 20);
        trace.stage("search");
        boolean allFiltered = filter.isEmpty() || (retrieved.isEmpty() && dao.eligible(filter).isEmpty());
        var sent = new LinkedHashMap<String, Hit>();
        var config = vector == null ? "FTS" : "HYBRID_RULE";
        Response result;
        if (retrieved.isEmpty()) {
            result = response(id, "NO_EVIDENCE", "NO_EVIDENCE");
        } else if (!stillAllowed(actor, session, retrieved)) {
            // Checked again right before any chunk text leaves Core for the reranker.
            result = response(id, "DENIED", "ACL_CHANGED");
        } else {
            var reranked = vector == null ? null : modelRerank(pipeline.reranker(), question, retrieved, topK, trace);
            trace.stage("rerank");
            if (reranked != null) config = "HYBRID_MODEL";
            var hits = reranked != null ? reranked
                    : vector == null ? retrieved.subList(0, Math.min(topK, retrieved.size())) : rerank(question, retrieved, topK);
            boolean degraded = vector == null || hits.stream().anyMatch(hit -> !hit.vectorReady())
                    || (pipeline.reranker() != null && reranked == null);
            result = stillAllowed(actor, session, hits) ? generate(id, actor, session, question, hits, sent, degraded, trace)
                    : response(id, "DENIED", "ACL_CHANGED");
            trace.stage("generate");
        }
        var latency = (int) Math.min(Integer.MAX_VALUE, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
        var auditReason = allFiltered ? "ALL_FILTERED" : result.outcomeReason();
        dao.record(session, pipeline, request.issueId(), LocalBlobStore.sha256(question.getBytes(UTF_8)),
                latency, result, auditReason, config, retrieved, sent, trace);
        return result;
    }

    /**
     * Release gate path: the same filter, search and ordering as {@link #query}, asked with the permissions of the
     * evaluation subject against the index the given pipeline built. It does not lock, generate or record a request.
     */
    @Override
    public Ranked rankForEvaluation(SessionContext subject, Pipeline pipeline, String question, int topK) {
        var filter = authorization.searchFilter(subject);
        if (filter.isEmpty()) return new Ranked(List.of(), List.of(), "NONE", true);
        var vector = embedding.query(pipeline.model(), question);
        var retrieved = dao.searchPipelineIndex(filter, KeywordQuery.of(question), pipeline, vector, 20);
        if (retrieved.isEmpty()) return new Ranked(retrieved, List.of(), vector == null ? "FTS" : "HYBRID_RULE", vector == null);
        var reranked = vector == null ? null : modelRerank(pipeline.reranker(), question, retrieved, topK, new Trace());
        var hits = reranked != null ? reranked
                : vector == null ? retrieved.subList(0, Math.min(topK, retrieved.size())) : rerank(question, retrieved, topK);
        var config = reranked != null ? "HYBRID_MODEL" : vector == null ? "FTS" : "HYBRID_RULE";
        boolean degraded = vector == null || hits.stream().anyMatch(hit -> !hit.vectorReady())
                || (pipeline.reranker() != null && reranked == null);
        return new Ranked(retrieved, hits, config, degraded);
    }

    private Response generate(UUID id, RequestActor actor, SessionContext session, String question, List<Hit> hits,
                              Map<String, Hit> sent, boolean degraded, Trace trace) {
        var adapter = generation.getIfAvailable();
        if (adapter == null) {
            return response(id, "AI_UNAVAILABLE", "MODEL_ERROR");
        }
        var sourceMap = new LinkedHashMap<String, String>();
        for (var hit : hits) {
            var key = "s" + (sent.size() + 1);
            sent.put(key, hit);
            sourceMap.put(key, hit.version().toString());
        }
        try {
            var result = adapter.generate(question, hits.stream().map(Hit::text).toList(), sourceMap, TOKEN_BUDGET,
                    PROMPT_VERSION);
            trace.generated(result.mode(), result.flags(), result.usage());
            if (!stillAllowed(actor, session, hits)) {
                return response(id, "DENIED", "ACL_CHANGED");
            }
            var flags = result.flags() == null ? List.<String>of() : result.flags();
            if (flags.contains("NO_EVIDENCE")) {
                return response(id, "NO_EVIDENCE", "NO_EVIDENCE");
            }
            // The AI service already removes links; this second check stays in case it did not.
            if (!MODES.contains(result.mode()) || OutputGuard.blocks(result.answer())) {
                return response(id, "FAILED", "OUTPUT_BLOCKED");
            }
            var keys = result.citationKeys();
            if (keys == null || keys.isEmpty() || !sourceMap.keySet().containsAll(keys)) {
                return response(id, "CITATION_FAILED", "OUTPUT_BLOCKED");
            }
            var sources = keys.stream().distinct().map(key -> sent.get(key).source(key)).toList();
            // The answer is still returned when links were removed or a source looked like an injection attempt;
            // the reason is kept for audit and evaluation.
            var reason = flags.contains("INJECTION_SUSPECTED") ? "INJECTION_SUSPECTED"
                    : flags.contains("OUTPUT_BLOCKED") ? "OUTPUT_BLOCKED" : null;
            return new Response(id, "ANSWERED", reason, degraded, result.mode(), result.answer(), sources);
        } catch (AiCallFailure failure) {
            return switch (failure.getMessage()) {
                case "AI_INVALID_RESPONSE" -> response(id, "CITATION_FAILED", "OUTPUT_BLOCKED");
                case "AI_TIMEOUT" -> response(id, "TIMEOUT", "TIMEOUT");
                default -> response(id, "AI_UNAVAILABLE", "MODEL_ERROR");
            };
        }
    }

    private boolean stillAllowed(RequestActor actor, SessionContext session, List<Hit> hits) {
        var current = login.current(actor.sessionId(), actor.accountId());
        if (!current.equals(session)) {
            return false;
        }
        var scopes = SOURCE_TYPES.stream().flatMap(type -> authorization.searchableScopes(current,
                hits.stream().filter(hit -> type.equals(hit.type())).map(Hit::resource).distinct().toList(), type).stream())
                .toList();
        return hits.stream().allMatch(hit -> scopes.contains(new ResourceSearchScope(current.organizationId(),
                hit.resource(), hit.acl(), hit.policyRevision())) && dao.isCurrent(current.organizationId(), hit));
    }

    /**
     * Orders candidates with the pipeline's rerank model. Returns null when the pipeline has no reranker or the model
     * fails, and the caller uses the rule-based order instead (the answer is then marked degraded).
     */
    private List<Hit> modelRerank(String model, String question, List<Hit> candidates, int limit, Trace trace) {
        var port = model == null ? null : retrievalModels.getIfAvailable();
        if (port == null) return null;
        List<Double> scores;
        try {
            scores = port.rerank(model, question, candidates.stream().map(Hit::text).toList());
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

    /** Development fallback: how many question words a chunk contains. */
    private List<Hit> rerank(String question, List<Hit> candidates, int limit) {
        return diversify(candidates.stream().sorted(Comparator.comparingDouble(
                (Hit hit) -> DevelopmentEmbedding.tokenCoverage(question, hit.text())).reversed()
                .thenComparing(Comparator.comparingDouble(Hit::rank).reversed()).thenComparing(Hit::chunk)).toList(), limit);
    }

    /** At most two chunks per document, so one long document cannot fill the whole context. */
    private List<Hit> diversify(List<Hit> ranked, int limit) {
        var counts = new HashMap<UUID, Integer>();
        var selected = new ArrayList<Hit>();
        for (var hit : ranked) {
            if (counts.merge(hit.resource(), 1, Integer::sum) <= 2) selected.add(hit);
            if (selected.size() == limit) break;
        }
        return selected;
    }

    private Response response(UUID id, String status, String reason) {
        return new Response(id, status, reason, true, null, null, List.of());
    }
}
