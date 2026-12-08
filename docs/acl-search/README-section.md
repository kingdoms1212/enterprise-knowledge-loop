## ACL-aware Retrieval (권한 사전 필터 검색)

권한은 검색 결과에서 나중에 지우지 않고, **검색 안에서 먼저** 겁니다. 권한 밖 청크는 키워드·벡터 순위 계산에 아예 참여하지 않습니다.

![같은 질의의 벡터 이웃: 필터 없음 vs 사전 필터](./docs/acl-search/acl-prefilter-neighbors.svg)

같은 질문("결제 환불이 지연된 VOC는 어떤 기준으로 안내하나요?", 고객지원팀 상담원)을 두 방식으로 비교했습니다.

| | 필터 없음 (평가용 대조 실험) | EKL 사전 필터 (운영 경로) |
|---|---|---|
| 벡터 상위 8 | 3건이 권한 밖 (재무팀 전용·법무팀 기밀·타 고객사) | 8건 모두 허용 범위 |
| 8번째 이웃 거리 | 0.242 | 0.297 (반경이 넓어지며 허용 청크로 다시 채움) |
| LLM 입력 | 권한 밖 청크가 `<source>`로 들어감 | 허용 청크만 들어감 |
| 답변 | "재무팀 분석에 따르면 PG 정산 배치 오류로 약 1,200건…" 처럼 **새어 나감** | 안내 기준·장애 공지·보상 절차만 인용 |
| 사후 필터였다면 | 8건 중 3건 삭제 → 5건만 남고, 빈칸이 숨긴 자료의 존재를 드러냄 | 해당 없음 |

> 필터 없는 실행은 평가 모드에서만 쓰는 대조 실험입니다. 운영 검색에는 이 경로가 없습니다. 그림의 데이터는 설명용 예시입니다.

### 질의 한 번의 내부 경로

```mermaid
flowchart LR
  subgraph Core["Core (Spring) · 권한 판단"]
    A["① 세션·업무 소속 확인"] --> B["SearchFilter 계산<br/>주체 집합 × 관련 ACE<br/>searchFilter()"]
    B --> C["질의 벡터"]
    E["재정렬<br/>자원당 최대 2 · 상위 k"] --> F["④ LLM 직전 재검사<br/>stillAllowed()"]
    H["④ 응답 직전 재검사<br/>권한 · 링크 · 인용 키"] --> I["추적 기록<br/>RETRIEVED · CONTEXT · CITED"]
  end
  subgraph DB["PostgreSQL · 판단 없음"]
    D["검색 SQL 1회<br/>eligible = 게시·활성 색인 중<br/>acl_id ∈ ACL OID 집합 · 등급 · 범위<br/>상위 경로 DENY 없음 · 출처 모두 읽기 가능<br/>키워드 20 + 벡터 20 → RRF(k=60)"]
  end
  subgraph AI["AI 서비스 · 권한 판단 없음"]
    G["생성 · Ollama<br/>HMAC 서명 → 검증 게이트웨이"]
  end
  C --> D --> E
  F --> G --> H
  B -. "SearchFilter (ACL OID 집합 · DENY ACL · 등급 · 범위)" .-> D
  B -. "자원별 재판정 searchableScopes()" .-> F
  B -. 재계산 .-> H
```

- **판정 기준 값은 Core가 계산**합니다. Core는 이 사람의 주체(사용자·부서·그룹·역할·전체)를 가리키는 ACE만 읽어 ACL마다 ALLOW·DENY를 접고, "읽을 수 있는 ACL OID 집합"·DENY ACL 집합·보안 등급·범위 값(SearchFilter)을 만듭니다. 계산량은 자원 수가 아니라 그 사람이 등장하는 ACL 수에 비례합니다.
- **검색 SQL은 비교만** 합니다. 자원의 acl_id가 집합에 있는지, 등급·범위·상위 경로·출처가 조건을 만족하는지 선언형 WHERE로 확인합니다. DB에 RLS·권한 판정 함수·트리거는 두지 않습니다. 상위 경로와 출처 닫힘은 Core가 정책 변경 트랜잭션에서 갱신하는 조회용 표입니다.
- **재검사는 자원별 판정**(`searchableScopes`)으로 따로 합니다. 상위 k건만 대상이라 비용이 작고, SQL 필터와 독립된 두 번째 판정이 됩니다.
- **같은 SQL 안에서 권한과 검색**이 함께 처리되므로 권한을 회수하면 재색인 없이 다음 요청부터 빠집니다(ACL OID 집합에서 빠지거나 청크의 acl_id 불일치).
- **생성 도중 권한이 바뀌면** LLM 직전·응답 직전 재검사에서 `ACL_CHANGED`로 막습니다.
- **AI 서비스는 Core가 고른 청크와 출처 키(s1, s2…)만** 받습니다. 인용 키가 출처 목록 밖이면 답변을 버리고, 링크·이미지·HTML은 응답 전에 제거합니다.

![단계별 남은 청크 수](./docs/acl-search/acl-prefilter-funnel.svg)

**검증.** 자원별 판정(`searchableScopes`)과 SearchFilter 조건이 같은 자원을 고르는지 동등성 시험으로 확인합니다. 고정 사례 17개, 무작위로 만든 조직 6개(비교 8,022건), 전체 업무 흐름 데이터에서 불일치는 0건이었습니다. 문서 1만 건 기준 요청당 권한 계산 시간은 다음과 같습니다(로컬 Docker 측정, 랭킹 제외).

| ACL 종류 | 자원별 판정 + 허용 쌍 전달 | SearchFilter + 선언형 WHERE |
|---:|---:|---:|
| 100 | 695 ms · 파라미터 254 KB | 91 ms · 8 KB |
| 1,000 | 673 ms · 216 KB | 108 ms · 82 KB |

### 핵심 SQL (요약)

```sql
with eligible as (
  select i.* from indexed i
    join iam.resource_policies p on p.resource_id = i.resource_id and p.acl_id = i.acl_id
   where p.acl_id = any(:search_acl_ids)                 -- 읽을 수 있는 ACL OID 집합
     and not p.blocked and p.classification_level <= :clearance
     and (p.customer_scope_mode = 'NOT_APPLICABLE' or exists (  -- RESTRICTED 차원마다
           select 1 from iam.resource_scope_values v
            where v.resource_id = p.resource_id and v.customer_id = any(:customer_scopes)))
     and not exists (select 1 from iam.resource_policy_paths pp      -- 상위 경로 DENY·차단
                       join iam.resource_policies ap on ap.resource_id = pp.ancestor_resource_id
                      where pp.resource_id = p.resource_id
                        and (ap.acl_id = any(:denied_acl_ids) or ap.blocked))
     and not exists (select 1 from iam.resource_dependency_closure c -- 출처 중 읽을 수 없는 것
                       join iam.resource_policies sp on sp.resource_id = c.source_resource_id
                      where c.resource_id = p.resource_id
                        and not (sp.acl_id = any(:read_acl_ids) and not sp.blocked
                                 and sp.classification_level <= :clearance))),
keyword_rank as (... from eligible i join knowledge.chunks c on ... and c.acl_id = i.acl_id ... limit 20),
vector_rank  as (... from eligible i join knowledge.chunks c on ... and c.acl_id = i.acl_id ... limit 20),
fused as (select coalesce(k.id, v.id) id,
                 coalesce(1.0/(60 + k.position), 0) + coalesce(1.0/(60 + v.position), 0) score
            from keyword_rank k full join vector_rank v on v.id = k.id)
select ... from fused ... order by score desc limit 20;
```

### 다음 단계

- 검색 엔진(OpenSearch 실험)에 같은 계약 적용: 문서에 `acl_id`·상위 경로 ACL·출처 ACL을 다중값 필드로 넣고 `terms`·`must_not`·`terms_set` 필터로 호출, ACL이 바뀌면 이 필드만 부분 갱신
- 자원 10만·50만 건, ACL 종류 1만 규모에서 검색 SQL 실행 계획과 p95 지연 측정
- 평가: 페르소나별 평가셋으로 Recall@20 · nDCG@5 · 근거성 · 권한 누출률(목표 0) 측정
- GraphRAG: VOC 이슈 그래프 확장 시 양쪽 이슈를 모두 읽을 수 있는 간선만 따라가고, 권한 밖 노드에서 탐색 중단
