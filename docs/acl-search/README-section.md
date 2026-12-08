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
    A["① 세션·업무 소속 확인"] --> B["허용 범위 계산<br/>searchableScopes()"]
    B --> C["질의 벡터"]
    E["재정렬<br/>자원당 최대 2 · 상위 k"] --> F["④ LLM 직전 재검사<br/>stillAllowed()"]
    H["④ 응답 직전 재검사<br/>권한 · 링크 · 인용 키"] --> I["추적 기록<br/>RETRIEVED · CONTEXT · CITED"]
  end
  subgraph DB["PostgreSQL · 판단 없음"]
    D["검색 SQL 1회<br/>eligible = 허용 쌍 ∩ 게시·활성 색인<br/>키워드 20 + 벡터 20 → RRF(k=60)"]
  end
  subgraph AI["AI 서비스 · 권한 판단 없음"]
    G["생성 · Ollama<br/>HMAC 서명 → 검증 게이트웨이"]
  end
  C --> D --> E
  F --> G --> H
  B -. "허용 쌍 (resource_id, acl_id, policy_revision)" .-> D
  B -. 재계산 .-> F
  B -. 재계산 .-> H
```

- **허용 범위는 Core가 계산**하고 DB는 넘겨받은 값으로 거르기만 합니다. DB에 RLS나 권한 판정 함수는 두지 않습니다.
- **같은 SQL 안에서 권한과 검색**이 함께 처리되므로 권한을 회수하면 재색인 없이 다음 요청부터 빠집니다(acl_id·policy_revision 불일치).
- **생성 도중 권한이 바뀌면** LLM 직전·응답 직전 재검사에서 `ACL_CHANGED`로 막습니다.
- **AI 서비스는 Core가 고른 청크와 출처 키(s1, s2…)만** 받습니다. 인용 키가 출처 목록 밖이면 답변을 버리고, 링크·이미지·HTML은 응답 전에 제거합니다.

![단계별 남은 청크 수](./docs/acl-search/acl-prefilter-funnel.svg)

### 핵심 SQL (요약)

```sql
with allowed as (select * from jsonb_to_recordset(:allowed)
                   as a(resource_id uuid, acl_id uuid, revision bigint)),
eligible as (select i.* from indexed i
               join allowed a on a.resource_id = i.resource_id
                             and a.acl_id = i.acl_id and a.revision = i.policy_revision),
keyword_rank as (... from eligible i join knowledge.chunks c on ... and c.acl_id = i.acl_id ... limit 20),
vector_rank  as (... from eligible i join knowledge.chunks c on ... and c.acl_id = i.acl_id ... limit 20),
fused as (select coalesce(k.id, v.id) id,
                 coalesce(1.0/(60 + k.position), 0) + coalesce(1.0/(60 + v.position), 0) score
            from keyword_rank k full join vector_rank v on v.id = k.id)
select ... from fused ... order by score desc limit 20;
```

### 다음 단계

- 규모 확장: 자원별 허용 쌍 대신 **ACL을 내용 해시로 재사용(ACL OID)** 하고, 질의 때는 "읽을 수 있는 ACL OID 집합"만 계산해 `acl_id = any(:acl_oids)`로 거르는 구조로 개선 예정
- 평가: 페르소나별 평가셋으로 Recall@20 · nDCG@5 · 근거성 · 권한 누출률(목표 0) 측정
- GraphRAG: VOC 이슈 그래프 확장 시 양쪽 이슈를 모두 읽을 수 있는 간선만 따라가고, 권한 밖 노드에서 탐색 중단
