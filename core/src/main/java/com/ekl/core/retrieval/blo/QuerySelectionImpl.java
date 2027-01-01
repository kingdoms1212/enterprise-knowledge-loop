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
// [S108] 2027-01-01 flow 분리·Service 경계 트랜잭션에 맞춤
package com.ekl.core.retrieval.blo;

import com.ekl.core.retrieval.DocumentQueryState;
import com.ekl.core.retrieval.DocumentNeighbor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import com.ekl.framework.session.SessionCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.ekl.core.retrieval.QueryRules.*;

/** Phase 3 of a question: the context, chosen and checked again before any text goes to the model (tx). */
@Component
class QuerySelectionImpl implements QuerySelection {
    private final DocumentQueryDao dao;
    private final CommandBlo commands;
    private final QueryChecks checks;
    private final int graphDepth;
    private final boolean graphSlot;
    private final boolean procedureSlot;
    private final int neighborChars;
    private final boolean slotFromContext;

    QuerySelectionImpl(DocumentQueryDao dao, CommandBlo commands, QueryChecks checks,
                   @Value("${ekl.retrieval.graph-depth:1}") int graphDepth,
                   @Value("${ekl.retrieval.graph-slot:true}") boolean graphSlot,
                   @Value("${ekl.retrieval.procedure-slot:false}") boolean procedureSlot,
                   @Value("${ekl.retrieval.neighbor-chars:400}") int neighborChars,
                   @Value("${ekl.retrieval.graph-slot-from-context:true}") boolean slotFromContext) {
        if (neighborChars < 0 || neighborChars > 2000) throw new IllegalArgumentException("ekl.retrieval.neighbor-chars must be 0..2000");
        this.dao = dao;
        this.commands = commands;
        this.checks = checks;
        this.graphDepth = graphDepth;
        this.graphSlot = graphSlot;
        this.procedureSlot = procedureSlot;
        this.neighborChars = neighborChars;
        this.slotFromContext = slotFromContext;
    }

    @Override
    public Prepared select(DocumentQueryState state, boolean retry, SessionCheck recheck) {
        if (state.early() == null) {
            commands.lockOrganizationForQuery(state.session().organizationId());
            // The policy epoch moves with every permission, publication and organization change. A move since the
            // search means the candidates were filtered with old permissions: search again rather than answer
            // "permission changed" for a change that may not touch this question.
            var current = dao.pipeline(state.session().organizationId()).orElse(null);
            if (retry && !state.pipeline().equals(current)) return null;
        }
        if (state.early() != null) return prepared(state, Map.of(), false, state.early());
        var retrieved = state.retrieved();
        if (state.reranked() != null) state.setConfig("HYBRID_MODEL");
        var hits = procedureSlot(state.question(), retrieved, graphSlot(false, state.filter(), state.pipeline(), state.keywords(),
                retrieved, state.reranked() != null ? state.reranked() : state.vector() == null
                        ? retrieved.subList(0, Math.min(state.topK(), retrieved.size()))
                        : ruleRerank(state.question(), retrieved, state.topK())));
        boolean degraded = state.vector() == null || hits.stream().anyMatch(hit -> !hit.vectorReady())
                || (state.pipeline().reranker() != null && state.reranked() == null);
        if (!checks.stillAllowed(recheck, state.session(), hits)) {
            return prepared(state, Map.of(), degraded, response(state.id(), "DENIED", "ACL_CHANGED"));
        }
        var sent = new LinkedHashMap<String, Hit>();
        for (var hit : withNeighbors(hits)) sent.put("s" + (sent.size() + 1), hit);
        return prepared(state, sent, degraded, null);
    }

    @Override
    public Prepared prepared(DocumentQueryState state, Map<String, Hit> sent, boolean degraded, Response early) {
        return new Prepared(state.id(), state.started(), state.session(), state.pipeline(), state.issueId(), state.question(),
                state.retrieved(), sent, state.config(), degraded, state.allFiltered(), state.trace(), early);
    }

    /**
     * Multi-hop context: the reranker scores each chunk against the question alone, so a resource that is only linked
     * to the best evidence (a runbook for the cause the top hit names) ranks low. When no graph candidate made the
     * context, the graph neighbour of the top hit takes the last place. Only a candidate already in {@code retrieved}
     * is used, so it went through the same filter and is checked again with the rest before any text is sent.
     */
    @Override
    public List<Hit> graphSlot(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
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
    @Override
    public List<Hit> withNeighbors(List<Hit> hits) {
        if (neighborChars <= 0 || hits.isEmpty()) return hits;
        var byHit = new HashMap<UUID, List<DocumentNeighbor>>();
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
    @Override
    public List<Hit> procedureSlot(String question, List<Hit> retrieved, List<Hit> hits) {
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
}
