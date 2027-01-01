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
import java.util.List;
import java.util.Map;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.framework.session.SessionCheck;

interface QuerySelection {
    Prepared select(DocumentQueryState state, boolean retry, SessionCheck recheck);

    Prepared prepared(DocumentQueryState state, Map<String, Hit> sent, boolean degraded, Response early);

    /**
     * Multi-hop context: the reranker scores each chunk against the question alone, so a resource that is only linked
     * to the best evidence (a runbook for the cause the top hit names) ranks low. When no graph candidate made the
     * context, the graph neighbour of the top hit takes the last place. Only a candidate already in {@code retrieved}
     * is used, so it went through the same filter and is checked again with the rest before any text is sent.
     */
    List<Hit> graphSlot(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
            List<Hit> retrieved, List<Hit> hits);

    /**
     * [S083] A chunk is often one sentence, so a runbook found by its last step ("충전 뒤 원래 업체로 되돌린다") reaches
     * the model without its first step. With {@code ekl.retrieval.neighbor-chars} above 0 each source carries the
     * nearest chunks of the same index revision and the same ACL, up to that many characters, in document order.
     * Only the text sent to the model changes: the source, its citation and its permission stay those of the hit.
     * Two hits of one revision become one source (fewer sources then, never other documents).
     */
    List<Hit> withNeighbors(List<Hit> hits);

    /**
     * [S083] Category as a priority, never a filter: when the question asks what to do and no document in the
     * context is a procedure (confirmed category, else the AI suggestion of that version), the best procedure
     * candidate already in {@code retrieved} takes the lowest place that is not the graph candidate. Candidates come
     * only from {@code retrieved}, so they passed the same permission filter and are checked again before sending.
     */
    List<Hit> procedureSlot(String question, List<Hit> retrieved, List<Hit> hits);
}
