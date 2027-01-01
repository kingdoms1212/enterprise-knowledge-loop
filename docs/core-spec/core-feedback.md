# core-feedback 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["FeedbackController"]
  end
  subgraph Service["Service"]
    n1["FeedbackService"]
  end
  subgraph BLO["BLO"]
    n2["FeedbackBlo"]
  end
  subgraph DAO["DAO"]
    n3["FeedbackDao"]
  end
  subgraph other["다른 영역"]
    n4["AuthorizationBlo"]
  end
  n2 --> n4
  n2 --> n3
  n0 --> n1
  n1 --> n2
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| Service | 1 |
| BLO | 1 |
| DAO | 1 |

## Controller

### FeedbackController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/feedback/controller/FeedbackController.java`](../../core/src/main/java/com/ekl/core/feedback/controller/FeedbackController.java)
- 주입받는 것: `FeedbackService`
- 기본 경로: `/`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/feedback` | submit | FeedbackSubmitRequest | ResponseEntity<FeedbackResultResponse> | - |

## Service

### FeedbackService / FeedbackServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/feedback/service/FeedbackService.java`](../../core/src/main/java/com/ekl/core/feedback/service/FeedbackService.java)
- 주입받는 것: `CurrentSession`, `FeedbackBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `submit(RequestActor, Feedback.Submit)` | Feedback.Result | - | 규칙 (쓰기) | NotFound 404, Unprocessable 422 |

## BLO

### FeedbackBlo / FeedbackBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/feedback/blo/FeedbackBlo.java`](../../core/src/main/java/com/ekl/core/feedback/blo/FeedbackBlo.java)
- 역할: One feedback per person and target.
- 주입받는 것: `FeedbackDao`, `AuthorizationBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `submit(SessionContext, Feedback.Submit)` | Feedback.Result | - | NotFound 404, Unprocessable 422 |

## DAO

### FeedbackDao / FeedbackDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/feedback/dao/FeedbackDao.java`](../../core/src/main/java/com/ekl/core/feedback/dao/FeedbackDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: ops.feedback
- Base: AppendOnlyDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `ownRequest(UUID, UUID, UUID)` | boolean | True when the query was asked by this person in this organization. | - |
| `existing(UUID, FeedbackRow)` | Optional<UUID> | Locks the author's feedback rows for the target and returns an existing one. | - |
| `insert(UUID, FeedbackRow)` | UUID | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AnswerFeedback | record | Feedback is written once and never changed. |
| FeedbackRow | record | targetKind is null for NEEDS_IMPROVEMENT on published knowledge (V17 comment). |
