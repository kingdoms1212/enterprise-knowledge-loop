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
import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.service.CommandService;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.GenerationPort;
import com.ekl.core.ai.RetrievalModelPort;
import com.ekl.core.retrieval.DevelopmentEmbedding;
import com.ekl.core.retrieval.KeywordQuery;
import com.ekl.core.retrieval.InternalLinks;
import com.ekl.core.retrieval.OutputGuard;
import com.ekl.core.retrieval.TextEmbedding;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
class DocumentQueryBloImpl implements DocumentQueryBlo {
    private static final List<String> SOURCE_TYPES = List.of("DOCUMENT", "KNOWLEDGE_VERSION");
    private static final Set<String> MODES = Set.of("DUMMY", "MODEL");
    /** The answer prompt when a pipeline version names none. */
    private static final String PROMPT_VERSION = "content-search-v1";
    private static final int TOKEN_BUDGET = 512;
    /** Graph candidates added to the 20 search candidates before rerank. */
    private static final int GRAPH_LIMIT = 6;
    private final LoginService login;
    private final AuthorizationService authorization;
    private final DocumentQueryDao dao;
    private final CommandService commands;
    private final ObjectProvider<GenerationPort> generation;
    private final ObjectProvider<RetrievalModelPort> retrievalModels;
    private final TextEmbedding embedding;
    private final int graphDepth;
    private final boolean graphLink;
    private final boolean graphSlot;
    private final boolean graphPathInContext;
    private final String answerPrompt;
    private final boolean procedureSlot;
    private final int neighborChars;
    private final boolean slotFromContext;
    private final com.ekl.framework.cluster.ClusterPermits permits;
    private final com.ekl.framework.cluster.ClusterSettings cluster;

    DocumentQueryBloImpl(LoginService login, AuthorizationService authorization, DocumentQueryDao dao, CommandService commands,
                         ObjectProvider<GenerationPort> generation, ObjectProvider<RetrievalModelPort> retrievalModels,
                         TextEmbedding embedding, @Value("${ekl.retrieval.graph-depth:1}") int graphDepth,
                         @Value("${ekl.retrieval.graph-link:false}") boolean graphLink,
                         @Value("${ekl.retrieval.graph-slot:true}") boolean graphSlot,
                         @Value("${ekl.retrieval.graph-path-in-context:true}") boolean graphPathInContext,
                         @Value("${ekl.retrieval.answer-prompt:}") String answerPrompt,
                         @Value("${ekl.retrieval.procedure-slot:false}") boolean procedureSlot,
                         @Value("${ekl.retrieval.neighbor-chars:400}") int neighborChars,
                         @Value("${ekl.retrieval.graph-slot-from-context:true}") boolean slotFromContext,
                         com.ekl.framework.cluster.ClusterPermits permits,
                         com.ekl.framework.cluster.ClusterSettings cluster) {
        this.permits = permits;
        this.cluster = cluster;
        if (graphDepth < -1 || graphDepth > 2) throw new IllegalArgumentException("ekl.retrieval.graph-depth must be -1..2");
        this.graphDepth = graphDepth;
        this.graphLink = graphLink;
        this.graphSlot = graphSlot;
        this.graphPathInContext = graphPathInContext;
        this.procedureSlot = procedureSlot;
        if (neighborChars < 0 || neighborChars > 2000) throw new IllegalArgumentException("ekl.retrieval.neighbor-chars must be 0..2000");
        this.neighborChars = neighborChars;
        this.slotFromContext = slotFromContext;
        // [S080] Evaluation only: answers every question with this prompt instead of the active pipeline's. A prompt
        // reaches users through a pipeline version that passed the release gate; this setting is for comparing a new
        // prompt on the same index before registering one, and the server says so when it starts.
        this.answerPrompt = answerPrompt == null ? "" : answerPrompt.strip();
        if (!this.answerPrompt.isEmpty()) {
            org.slf4j.LoggerFactory.getLogger(DocumentQueryBloImpl.class)
                    .warn("ekl.retrieval.answer-prompt={} overrides the pipeline's answer prompt (evaluation only)",
                            this.answerPrompt);
        }
        this.login = login;
        this.authorization = authorization;
        this.dao = dao;
        this.commands = commands;
        this.generation = generation;
        this.retrievalModels = retrievalModels;
        this.embedding = embedding;
    }

    @Override
    public Flow start(RequestActor actor, Request request) {
        var flow = new Flow();
        String question = request.question() == null ? "" : request.question().strip();
        int topK = request.topK() == null ? 5 : request.topK();
        if (question.isBlank() || question.length() > 1000 || question.indexOf(0) >= 0 || topK < 1 || topK > 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        flow.question = question;
        flow.topK = topK;
        flow.issueId = request.issueId();
        var entry = actor.context() != null ? actor.context() : login.current(actor);
        commands.lockOrganizationForQuery(entry.organizationId());
        flow.session = login.current(actor);
        if (request.issueId() != null) {
            var read = authorization.checkRead(flow.session, request.issueId(), "ISSUE");
            if (!read.allowed() || read.emergency()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
        }
        flow.pipeline = dao.pipeline(flow.session.organizationId()).orElse(null);
        if (flow.pipeline == null) flow.early = response(flow.id, "AI_UNAVAILABLE", "MODEL_ERROR");
        return flow;
    }

    /**
     * The question vector comes from the same model the active pipeline indexed with; no vector means keyword-only
     * search, shown to the user as degraded. The embedding call alone can take up to 20 seconds, which is why it no
     * longer runs inside the search transaction.
     */
    @Override
    public void understand(Flow flow) {
        if (flow.early != null) return;
        flow.trace.stage("start");
        flow.vector = embedding.query(flow.pipeline.model(), flow.question);
        flow.keywords = keywords(flow.pipeline, flow.question);
        flow.trace.stage("embed");
    }

    @Override
    public void retrieve(RequestActor actor, Flow flow) {
        if (flow.early != null) return;
        commands.lockOrganizationForQuery(flow.session.organizationId());
        var pipeline = dao.pipeline(flow.session.organizationId()).orElse(null);
        if (pipeline == null) {
            flow.early = response(flow.id, "AI_UNAVAILABLE", "MODEL_ERROR");
            return;
        }
        // Another pipeline was activated after the question was embedded: its index cannot be searched with the old
        // vector or morphemes, so this question runs keyword-only on the new index (degraded).
        if (!java.util.Objects.equals(pipeline.model(), flow.pipeline.model())) flow.vector = null;
        if (pipeline.kiwi() != flow.pipeline.kiwi()) flow.keywords = KeywordQuery.of(flow.question);
        flow.pipeline = pipeline;
        // Core computes the readable ACL ids, clearance and scope values once; the search SQL compares policy
        // columns with them (ADR15). An empty filter means nothing is searchable and no SQL runs.
        var filter = authorization.searchFilter(flow.session);
        flow.filter = filter;
        flow.trace.filter(filter.searchAclIds().size());
        flow.trace.stage("filter");
        var retrieved = filter.isEmpty() ? List.<Hit>of()
                : dao.search(filter, flow.keywords, pipeline, flow.vector, 20);
        flow.trace.stage("search");
        retrieved = withGraph(false, filter, pipeline, flow.keywords, retrieved);
        flow.trace.stage("graph");
        flow.retrieved = retrieved;
        flow.allFiltered = filter.isEmpty() || (retrieved.isEmpty() && dao.eligible(filter).isEmpty());
        flow.config = flow.vector == null ? "FTS" : "HYBRID_RULE";
        flow.reranked = null;
        if (retrieved.isEmpty()) {
            flow.early = response(flow.id, "NO_EVIDENCE", "NO_EVIDENCE");
        } else if (!stillAllowed(actor, flow.session, retrieved)) {
            // Checked right before any chunk text leaves Core for the reranker.
            flow.early = response(flow.id, "DENIED", "ACL_CHANGED");
        }
    }

    @Override
    public void rerank(Flow flow) {
        if (flow.early != null) return;
        flow.reranked = flow.vector == null ? null
                : modelRerank(flow.pipeline.reranker(), flow.question, flow.retrieved, flow.topK, flow.trace);
        flow.trace.stage("rerank");
    }

    @Override
    public Prepared select(RequestActor actor, Flow flow, boolean retry) {
        if (flow.early == null) {
            commands.lockOrganizationForQuery(flow.session.organizationId());
            // The policy epoch moves with every permission, publication and organization change. A move since the
            // search means the candidates were filtered with old permissions: search again rather than answer
            // "permission changed" for a change that may not touch this question.
            var current = dao.pipeline(flow.session.organizationId()).orElse(null);
            if (retry && !flow.pipeline.equals(current)) return null;
        }
        if (flow.early != null) return prepared(flow, Map.of(), false, flow.early);
        var retrieved = flow.retrieved;
        if (flow.reranked != null) flow.config = "HYBRID_MODEL";
        var hits = procedureSlot(flow.question, retrieved, graphSlot(false, flow.filter, flow.pipeline, flow.keywords,
                retrieved, flow.reranked != null ? flow.reranked : flow.vector == null
                        ? retrieved.subList(0, Math.min(flow.topK, retrieved.size()))
                        : rerank(flow.question, retrieved, flow.topK)));
        boolean degraded = flow.vector == null || hits.stream().anyMatch(hit -> !hit.vectorReady())
                || (flow.pipeline.reranker() != null && flow.reranked == null);
        if (!stillAllowed(actor, flow.session, hits)) {
            return prepared(flow, Map.of(), degraded, response(flow.id, "DENIED", "ACL_CHANGED"));
        }
        var sent = new LinkedHashMap<String, Hit>();
        for (var hit : withNeighbors(hits)) sent.put("s" + (sent.size() + 1), hit);
        return prepared(flow, sent, degraded, null);
    }

    private Prepared prepared(Flow flow, Map<String, Hit> sent, boolean degraded, Response early) {
        return new Prepared(flow.id, flow.started, flow.session, flow.pipeline, flow.issueId, flow.question,
                flow.retrieved, sent, flow.config, degraded, flow.allFiltered, flow.trace, early);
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

    @Override
    public Response finish(RequestActor actor, Prepared prepared, Generation generated) {
        var session = prepared.session();
        commands.lockOrganizationForQuery(session.organizationId());
        var sent = prepared.sent();
        Response result;
        if (prepared.early() != null) {
            result = prepared.early();
        } else if (generated == null || generated.answer() == null) {
            result = failed(prepared.id(), generated == null ? "AI_UNAVAILABLE" : generated.failure());
        } else {
            // A permission or policy change committed while the model was writing is caught here, under the lock
            // that permission changes take exclusively.
            var hits = List.copyOf(sent.values());
            result = stillAllowed(actor, session, hits) ? accept(prepared, generated.answer())
                    : response(prepared.id(), "DENIED", "ACL_CHANGED");
        }
        if (prepared.pipeline() == null) return result;
        var latency = (int) Math.min(Integer.MAX_VALUE,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - prepared.started()));
        var auditReason = prepared.allFiltered() ? "ALL_FILTERED" : result.outcomeReason();
        var recorded = result.status().equals("ANSWERED") || generated != null ? sent : Map.<String, Hit>of();
        dao.record(session, prepared.pipeline(), prepared.issueId(),
                LocalBlobStore.sha256(prepared.question().getBytes(UTF_8)), latency, result, auditReason,
                prepared.config(), prepared.retrieved(), new LinkedHashMap<>(recorded), prepared.trace());
        return result;
    }

    /**
     * Release gate path: the same filter, search and ordering as {@link #query}, asked with the permissions of the
     * evaluation subject against the index the given pipeline built. It does not lock, generate or record a request.
     */
    @Override
    public List<com.ekl.core.retrieval.DocumentQuery.Found> found(RequestActor actor, Flow flow) {
        if (flow.early != null) return "DENIED".equals(flow.early.status()) ? null : List.of();
        commands.lockOrganizationForQuery(flow.session.organizationId());
        var hits = flow.reranked != null ? flow.reranked : flow.vector == null
                ? flow.retrieved.subList(0, Math.min(flow.topK, flow.retrieved.size()))
                : rerank(flow.question, flow.retrieved, flow.topK);
        if (!stillAllowed(actor, flow.session, hits)) return null;
        return hits.stream().map(hit -> new com.ekl.core.retrieval.DocumentQuery.Found(hit.resource(), hit.type(),
                hit.version(), hit.title(), hit.text())).toList();
    }

    @Override
    public List<com.ekl.core.retrieval.DocumentQuery.Found> related(RequestActor actor, UUID resource, String title,
                                                                    int limit) {
        var session = login.current(actor);
        commands.lockOrganizationForQuery(session.organizationId());
        var pipeline = dao.pipeline(session.organizationId()).orElse(null);
        var filter = authorization.searchFilter(session);
        if (pipeline == null || graphDepth < 0 || filter.isEmpty()) return List.of();
        var seeds = dao.eligibleRevisions(filter, resource);
        if (seeds.isEmpty()) return List.of();
        var keywords = KeywordQuery.of(title == null ? "" : title);
        var hits = withNeighbors(dao.graphNeighbors(false, filter, pipeline, seeds, keywords, graphDepth, limit));
        if (!stillAllowed(actor, session, hits)) return null;
        return hits.stream().map(hit -> new com.ekl.core.retrieval.DocumentQuery.Found(hit.resource(), hit.type(),
                hit.version(), hit.title(), contextText(hit, true))).toList();
    }

    @Override
    public Ranked rankForEvaluation(SessionContext subject, Pipeline pipeline, String question, int topK) {
        var filter = authorization.searchFilter(subject);
        if (filter.isEmpty()) return new Ranked(List.of(), List.of(), "NONE", true);
        var vector = embedding.query(pipeline.model(), question);
        var keywords = keywords(pipeline, question);
        var retrieved = withGraph(true, filter, pipeline, keywords,
                dao.searchPipelineIndex(filter, keywords, pipeline, vector, 20));
        if (retrieved.isEmpty()) return new Ranked(retrieved, List.of(), vector == null ? "FTS" : "HYBRID_RULE", vector == null);
        var reranked = vector == null ? null : modelRerank(pipeline.reranker(), question, retrieved, topK, new Trace());
        var hits = procedureSlot(question, retrieved, graphSlot(true, filter, pipeline, keywords, retrieved,
                reranked != null ? reranked : vector == null ? retrieved.subList(0, Math.min(topK, retrieved.size()))
                        : rerank(question, retrieved, topK)));
        var config = reranked != null ? "HYBRID_MODEL" : vector == null ? "FTS" : "HYBRID_RULE";
        boolean degraded = vector == null || hits.stream().anyMatch(hit -> !hit.vectorReady())
                || (pipeline.reranker() != null && reranked == null);
        return new Ranked(retrieved, withNeighbors(hits), config, degraded);
    }

    @Override
    public com.ekl.core.retrieval.DocumentQuery.Probe probeGeneration(Pipeline pipeline, String question, List<Hit> hits) {
        var sent = new LinkedHashMap<String, Hit>();
        for (var hit : hits) sent.put("s" + (sent.size() + 1), hit);
        var id = UUID.randomUUID();
        // [S080] The evaluated pipeline goes along so the probe answers with that pipeline's prompt.
        var prepared = new Prepared(id, System.nanoTime(), null, pipeline, null, question, hits, sent, null, false, false,
                new Trace(), hits.isEmpty() ? response(id, "NO_EVIDENCE", "NO_EVIDENCE") : null);
        var generated = generate(prepared);
        var result = prepared.early() != null ? prepared.early()
                : generated.answer() == null ? failed(id, generated.failure()) : accept(prepared, generated.answer());
        var flags = generated == null || generated.answer() == null || generated.answer().flags() == null ? List.<String>of()
                : generated.answer().flags();
        return new com.ekl.core.retrieval.DocumentQuery.Probe(result.status(), result.outcomeReason(), result.answer(), flags);
    }

    /** Output checks on a generated answer; the answer is only returned when every one passes. */
    private Response accept(Prepared prepared, GenerationPort.GeneratedAnswer result) {
        var id = prepared.id();
        var sent = prepared.sent();
        var flags = result.flags() == null ? List.<String>of() : result.flags();
        if (flags.contains("NO_EVIDENCE")) {
            return response(id, "NO_EVIDENCE", "NO_EVIDENCE");
        }
        // The AI service already removes links; this second check stays in case it did not.
        if (!MODES.contains(result.mode()) || OutputGuard.blocks(result.answer())) {
            return response(id, "FAILED", "OUTPUT_BLOCKED");
        }
        var keys = result.citationKeys();
        if (keys == null || keys.isEmpty() || !sent.keySet().containsAll(keys)) {
            return response(id, "CITATION_FAILED", "OUTPUT_BLOCKED");
        }
        var sources = keys.stream().distinct().map(key -> sent.get(key).source(key)).toList();
        // [S074] A link to an EKL detail page stays only when the asking user may read its target now (checked under
        // the same query lock as the sources); otherwise only its text stays. The release-gate probe has no reader,
        // so it keeps none.
        var session = prepared.session();
        var answer = InternalLinks.keepReadable(result.answer(), (type, resource) -> session != null
                && readable(session, type, resource)).answer();
        // The answer is still returned when links were removed or a source looked like an injection attempt;
        // the reason is kept for audit and evaluation.
        var reason = flags.contains("INJECTION_SUSPECTED") ? "INJECTION_SUSPECTED"
                : flags.contains("OUTPUT_BLOCKED") ? "OUTPUT_BLOCKED" : null;
        return new Response(id, "ANSWERED", reason, prepared.degraded(), result.mode(), answer, sources);
    }

    private boolean readable(SessionContext session, String type, UUID resource) {
        var access = authorization.checkRead(session, resource, type);
        return access.allowed() && !access.emergency();
    }

    private Response failed(UUID id, String failure) {
        return switch (failure == null ? "" : failure) {
            case "AI_INVALID_RESPONSE" -> response(id, "CITATION_FAILED", "OUTPUT_BLOCKED");
            case "AI_TIMEOUT" -> response(id, "TIMEOUT", "TIMEOUT");
            default -> response(id, "AI_UNAVAILABLE", "MODEL_ERROR");
        };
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
     * [S063] A pipeline that indexed chunks as Kiwi morphemes is searched with the question's morphemes. When the
     * analyzer is not reachable the particle-stripping query is used; it still matches most morpheme tokens by prefix.
     */
    private String keywords(Pipeline pipeline, String question) {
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
     * GraphRAG: adds resources linked to the search hits through the knowledge graph, after the search and before
     * rerank, so the reranker decides whether they belong in the context. The graph query uses the same filter as
     * the search; a candidate also passes the same per-hit checks as every other one before any text leaves Core.
     * A graph depth of -1 turns the graph off (evaluation baseline).
     */
    private List<Hit> withGraph(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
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

    /**
     * Multi-hop context: the reranker scores each chunk against the question alone, so a resource that is only linked
     * to the best evidence (a runbook for the cause the top hit names) ranks low. When no graph candidate made the
     * context, the graph neighbour of the top hit takes the last place. Only a candidate already in {@code retrieved}
     * is used, so it went through the same filter and is checked again with the rest before any text is sent.
     */
    List<Hit> graphSlot(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
                                List<Hit> retrieved, List<Hit> hits) {
        if (!graphSlot || graphDepth < 0 || hits.isEmpty() || hits.stream().anyMatch(Hit::fromGraph)) return hits;
        if (slotFromContext) return slotFromContext(pipelineIndex, filter, pipeline, keywords, retrieved, hits);
        var neighbor = dao.graphNeighbors(pipelineIndex, filter, pipeline, List.of(hits.get(0).revision()), keywords,
                graphDepth, 1);
        if (neighbor.isEmpty()) return hits;
        var revision = neighbor.get(0).revision();
        var candidate = retrieved.stream().filter(hit -> hit.fromGraph() && hit.revision().equals(revision)).findFirst();
        if (candidate.isEmpty()) return hits;
        // With a single hit the neighbour is added beside it; otherwise it takes the lowest place.
        var slotted = new ArrayList<>(hits.size() < 2 ? hits : hits.subList(0, hits.size() - 1));
        slotted.add(candidate.get());
        return List.copyOf(slotted);
    }

    /**
     * [S083] A chunk is often one sentence, so a runbook found by its last step ("충전 뒤 원래 업체로 되돌린다") reaches
     * the model without its first step. With {@code ekl.retrieval.neighbor-chars} above 0 each source carries the
     * nearest chunks of the same index revision and the same ACL, up to that many characters, in document order.
     * Only the text sent to the model changes: the source, its citation and its permission stay those of the hit.
     * Two hits of one revision become one source (fewer sources then, never other documents).
     */
    List<Hit> withNeighbors(List<Hit> hits) {
        if (neighborChars <= 0 || hits.isEmpty()) return hits;
        var byHit = new HashMap<UUID, List<DocumentQueryDao.Neighbor>>();
        for (var near : dao.neighbors(hits.stream().map(Hit::chunk).toList(), neighborChars)) {
            byHit.computeIfAbsent(near.hit(), key -> new ArrayList<>()).add(near);
        }
        // Chunks of one revision become one source: the higher-ranked hit carries them in document order and the
        // others leave the context, so the model reads a runbook once and whole rather than in pieces.
        var merged = new LinkedHashMap<UUID, List<Hit>>();
        for (var hit : hits) merged.computeIfAbsent(hit.revision(), key -> new ArrayList<>()).add(hit);
        var result = new ArrayList<Hit>();
        for (var group : merged.values()) {
            var hit = group.get(0);
            var ordinals = new HashMap<UUID, Integer>();
            var texts = new HashMap<Integer, String>();
            for (var sibling : group) {
                for (var near : byHit.getOrDefault(sibling.chunk(), List.of())) {
                    if (near.distance() == 0) texts.put(near.ordinal(), sibling.text());
                }
            }
            int chars = 0;
            for (var near : byHit.getOrDefault(hit.chunk(), List.of())) {
                if (texts.containsKey(near.ordinal())) continue;
                if (chars + near.text().length() > neighborChars) continue;
                texts.put(near.ordinal(), near.text());
                chars += near.text().length();
            }
            if (texts.size() < 2) {
                result.addAll(group);
                continue;
            }
            var text = String.join("\n", new java.util.TreeMap<>(texts).values());
            result.add(new Hit(hit.chunk(), hit.revision(), hit.resource(), hit.type(), hit.version(), hit.acl(),
                    hit.policyRevision(), hit.versionNumber(), hit.title(), hit.page(), hit.paragraph(), text, hit.rank(),
                    hit.vectorReady(), hit.keywordRank(), hit.vectorRank(), hit.graphHops(), hit.graphLink(), hit.path()));
        }
        return List.copyOf(result);
    }

    /** [S083] A question that asks what to do ("어떻게", "조치" ...), not what something is. */
    private static final java.util.regex.Pattern ACTION_QUESTION =
            java.util.regex.Pattern.compile("어떻게|방법|조치|해결|대처|대응|처리해");

    /**
     * [S083] Category as a priority, never a filter: when the question asks what to do and no document in the
     * context is a procedure (confirmed category, else the AI suggestion of that version), the best procedure
     * candidate already in {@code retrieved} takes the lowest place that is not the graph candidate. Candidates come
     * only from {@code retrieved}, so they passed the same permission filter and are checked again before sending.
     */
    List<Hit> procedureSlot(String question, List<Hit> retrieved, List<Hit> hits) {
        if (!procedureSlot || hits.size() < 2 || !ACTION_QUESTION.matcher(question).find()) return hits;
        var versions = retrieved.stream().filter(hit -> "DOCUMENT".equals(hit.type())).map(Hit::version).distinct().toList();
        if (versions.isEmpty()) return hits;
        var categories = dao.documentCategories(versions);
        if (hits.stream().anyMatch(hit -> "PROCEDURE".equals(categories.get(hit.version())))) return hits;
        var inContext = hits.stream().map(Hit::resource).collect(java.util.stream.Collectors.toSet());
        var procedures = retrieved.stream().filter(hit -> !inContext.contains(hit.resource())
                && "PROCEDURE".equals(categories.get(hit.version()))).toList();
        if (procedures.isEmpty()) return hits;
        // A procedure the knowledge graph tied to the context comes first; otherwise the best-ranked one.
        var chosen = procedures.stream().filter(Hit::fromGraph).findFirst().orElse(procedures.get(0));
        var slotted = new ArrayList<>(hits);
        int place = slotted.size() - 1;
        if (slotted.get(place).fromGraph()) place--;
        slotted.set(place, chosen);
        return List.copyOf(slotted);
    }

    /**
     * [S083] The words of a question often match look-alike documents better than the record that names the cause, so
     * the top hit is a look-alike and its graph neighbour is not the runbook. Here every context hit is a seed, and the
     * neighbour of the highest-ranked seed that has one takes the last place. As before, only a neighbour that is also
     * a search candidate (same filter) is used, and it is checked again with the rest before any text is sent.
     */
    private List<Hit> slotFromContext(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
                                      List<Hit> retrieved, List<Hit> hits) {
        var seeds = hits.stream().map(Hit::revision).distinct().toList();
        var inContext = hits.stream().map(Hit::revision).collect(java.util.stream.Collectors.toSet());
        var candidates = retrieved.stream().map(Hit::revision).collect(java.util.stream.Collectors.toSet());
        var neighbors = dao.graphNeighbors(pipelineIndex, filter, pipeline, seeds, keywords, graphDepth, 10).stream()
                .filter(hit -> hit.path() != null && !inContext.contains(hit.revision())
                        && candidates.contains(hit.revision()))
                .toList();
        for (var seed : seeds) {
            var chosen = neighbors.stream().filter(hit -> seed.equals(hit.path().seedRevision())).findFirst();
            if (chosen.isEmpty()) continue;
            var slotted = new ArrayList<>(hits);
            if (hits.size() < 2) {
                slotted.add(chosen.get());
                return List.copyOf(slotted);
            }
            // The lowest place that is not the seed itself, so the walk shown with the source starts in the context.
            int place = slotted.size() - 1;
            if (slotted.get(place).revision().equals(seed)) place--;
            slotted.set(place, chosen.get());
            return List.copyOf(slotted);
        }
        return hits;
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

    static String contextText(Hit hit, boolean withPath) {
        var path = hit.path();
        if (!withPath || path == null) return hit.text();
        var line = new StringBuilder("연결: '").append(path.seedTitle()).append("'에 나온 ").append(path.viaName());
        for (var type : path.relationTypes()) line.append(" → ").append(RELATION_WORDS.getOrDefault(type, type));
        if (path.reachedName() != null && !path.reachedName().equals(path.viaName())) {
            line.append(" → ").append(path.reachedName());
        }
        return line.append(" (이 자료는 그 연결로 찾은 자료)\n").append(hit.text()).toString();
    }

    private static final Map<String, String> RELATION_WORDS =
            Map.of("CAUSED_BY", "원인", "RESOLVED_BY", "조치", "AFFECTS", "영향");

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
