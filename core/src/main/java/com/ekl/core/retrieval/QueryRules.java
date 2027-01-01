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
// [S108] 2027-01-01 질의 단계(BLO)와 모델 호출(flow)이 같이 쓰는 계산이라 모델 패키지로
package com.ekl.core.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Response;

/** Calculations every query phase shares; no state, no database, no model. */
public final class QueryRules {
    public static final List<String> SOURCE_TYPES = List.of("DOCUMENT", "KNOWLEDGE_VERSION");
    public static final Set<String> MODES = Set.of("DUMMY", "MODEL");
    /** The answer prompt when a pipeline version names none. */
    public static final String PROMPT_VERSION = "content-search-v1";
    public static final int TOKEN_BUDGET = 512;
    /** Graph candidates added to the 20 search candidates before rerank. */
    public static final int GRAPH_LIMIT = 6;

    private QueryRules() {
    }

    public static String contextText(Hit hit, boolean withPath) {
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
    public static List<Hit> ruleRerank(String question, List<Hit> candidates, int limit) {
        return diversify(candidates.stream().sorted(Comparator.comparingDouble(
                (Hit hit) -> DevelopmentEmbedding.tokenCoverage(question, hit.text())).reversed()
                .thenComparing(Comparator.comparingDouble(Hit::rank).reversed()).thenComparing(Hit::chunk)).toList(), limit);
    }

    /** At most two chunks per document, so one long document cannot fill the whole context. */
    public static List<Hit> diversify(List<Hit> ranked, int limit) {
        var counts = new HashMap<UUID, Integer>();
        var selected = new ArrayList<Hit>();
        for (var hit : ranked) {
            if (counts.merge(hit.resource(), 1, Integer::sum) <= 2) selected.add(hit);
            if (selected.size() == limit) break;
        }
        return selected;
    }

    public static Response response(UUID id, String status, String reason) {
        return new Response(id, status, reason, true, null, null, List.of());
    }

    public static Response failed(UUID id, String failure) {
        return switch (failure == null ? "" : failure) {
            case "AI_INVALID_RESPONSE" -> response(id, "CITATION_FAILED", "OUTPUT_BLOCKED");
            case "AI_TIMEOUT" -> response(id, "TIMEOUT", "TIMEOUT");
            default -> response(id, "AI_UNAVAILABLE", "MODEL_ERROR");
        };
    }
}
