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

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Component;

import static com.ekl.core.retrieval.QueryRules.*;

/** The permission re-checks between a question's phases. */
@Component
class QueryChecksImpl implements QueryChecks {
    private final AuthorizationBlo authorization;
    private final DocumentQueryDao dao;

    QueryChecksImpl(AuthorizationBlo authorization, DocumentQueryDao dao) {
        this.authorization = authorization;
        this.dao = dao;
    }

    /**
     * The asker's session is unchanged and every hit is still searchable under the same policy, read again now. Run
     * before any chunk text leaves Core (rerank, answer) and before an answer is returned.
     */
    @Override
    public boolean stillAllowed(SessionCheck recheck, SessionContext session, List<Hit> hits) {
        var current = recheck.current();
        if (!current.equals(session)) {
            return false;
        }
        var scopes = SOURCE_TYPES.stream().flatMap(type -> authorization.searchableScopes(current,
                hits.stream().filter(hit -> type.equals(hit.type())).map(Hit::resource).distinct().toList(), type).stream())
                .toList();
        return hits.stream().allMatch(hit -> scopes.contains(new ResourceSearchScope(current.organizationId(),
                hit.resource(), hit.acl(), hit.policyRevision())) && dao.isCurrent(current.organizationId(), hit));
    }

    @Override
    public boolean readable(SessionContext session, String type, UUID resource) {
        var access = authorization.checkRead(session, resource, type);
        return access.allowed() && !access.emergency();
    }
}
