# core-distribution 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["DistributionCommandController"]
    n1["DistributionInboxController"]
  end
  subgraph Service["Service"]
    n2["DistributionCommandService"]
    n3["DistributionDeliveryService"]
    n4["DistributionInboxService"]
  end
  subgraph BLO["BLO"]
    n5["DistributionBlo"]
    n6["DistributionCommandBlo"]
    n7["DistributionDeliveryBlo"]
    n8["DistributionInboxBlo"]
  end
  subgraph DAO["DAO"]
    n9["DistributionDao"]
    n10["DistributionInboxDao"]
  end
  subgraph worker["작업자"]
    n11["DistributionDeliveryScheduler"]
  end
  subgraph other["다른 영역"]
    n12["AuthorizationBlo"]
    n13["CommandBlo"]
    n14["OutboxDao"]
  end
  n5 --> n9
  n6 --> n12
  n6 --> n13
  n6 --> n9
  n0 --> n2
  n2 --> n6
  n7 --> n12
  n7 --> n13
  n7 --> n9
  n7 --> n14
  n11 --> n3
  n3 --> n7
  n8 --> n12
  n8 --> n10
  n1 --> n4
  n4 --> n13
  n4 --> n8
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 2 |
| Service | 3 |
| BLO | 4 |
| DAO | 2 |
| 작업자 | 1 |

## Controller

### DistributionCommandController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/distribution/controller/DistributionCommandController.java`](../../core/src/main/java/com/ekl/core/distribution/controller/DistributionCommandController.java)
- 주입받는 것: `DistributionCommandService`
- 기본 경로: `/api/v1/distributions`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/distributions` | create | DistributionPlanRequest | Map<String, Object> | - |
| POST `/api/v1/distributions/preview` | preview | DistributionPreviewRequest | DistributionPreviewResultResponse | - |
| POST `/api/v1/distributions/{id}/acknowledgements` | acknowledge | - | Map<String, Object> | - |
| POST `/api/v1/distributions/{id}/redeliver` | redeliver | - | Map<String, Object> | - |

### DistributionInboxController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/distribution/controller/DistributionInboxController.java`](../../core/src/main/java/com/ekl/core/distribution/controller/DistributionInboxController.java)
- 주입받는 것: `DistributionInboxService`
- 기본 경로: `/`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/distributions/inbox` | list | - | CursorPage<DistributionInboxItemResponse> | - |

## Service

### DistributionCommandService / DistributionCommandServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/distribution/service/DistributionCommandService.java`](../../core/src/main/java/com/ekl/core/distribution/service/DistributionCommandService.java)
- 주입받는 것: `DistributionCommandBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `create(RequestActor, String, DistributionPlan)` | CommandResult | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `preview(RequestActor, DistributionPreview.Request)` | DistributionPreview.Result | - | 있음 | Forbidden 403, NotFound 404, Unprocessable 422 |
| `departments(RequestActor)` | List<TargetDepartmentNode> | - | 없음 | Forbidden 403 |
| `redeliver(RequestActor, UUID, String)` | CommandResult | - | 있음 | Conflict 409, NotFound 404, Unavailable 503 |
| `acknowledge(RequestActor, UUID)` | OffsetDateTime | - | 있음 | NotFound 404, Unavailable 503 |

### DistributionDeliveryService / DistributionDeliveryServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/distribution/service/DistributionDeliveryService.java`](../../core/src/main/java/com/ekl/core/distribution/service/DistributionDeliveryService.java)
- 주입받는 것: `DistributionDeliveryBlo`, `PlatformTransactionManager`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `deliverNext()` | boolean | Delivers the oldest ready distribution. | 없음 | Unavailable 503 |

### DistributionInboxService / DistributionInboxServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/distribution/service/DistributionInboxService.java`](../../core/src/main/java/com/ekl/core/distribution/service/DistributionInboxService.java)
- 주입받는 것: `CurrentSession`, `CommandBlo`, `DistributionInboxBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `list(RequestActor, String, int)` | CursorPage<DistributionInbox.Item> | - | 있음 (readOnly = true) | Unavailable 503 |

## BLO

### DistributionBlo / DistributionBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/distribution/blo/DistributionBlo.java`](../../core/src/main/java/com/ekl/core/distribution/blo/DistributionBlo.java)
- 주입받는 것: `DistributionDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findReadable(UUID, ReadScope)` | Optional<DistributionSummary> | The row id under a permission decision made for that same resource (empty for another resource). | - |

### DistributionCommandBlo / DistributionCommandBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/distribution/blo/DistributionCommandBlo.java`](../../core/src/main/java/com/ekl/core/distribution/blo/DistributionCommandBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `DistributionDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `create(SessionContext, String, DistributionPlan)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `preview(SessionContext, DistributionPreview.Request)` | DistributionPreview.Result | Counts only (3.8.4): readable, outside the sharing scope, or below the classification. | Forbidden 403, NotFound 404, Unprocessable 422 |
| `departments(SessionContext)` | List<TargetDepartmentNode> | - | Forbidden 403 |
| `redeliver(SessionContext, UUID, String)` | CommandResult | - | Conflict 409, NotFound 404, Unavailable 503 |
| `acknowledge(SessionContext, UUID)` | OffsetDateTime | - | NotFound 404, Unavailable 503 |
| `planAutomatic(SessionContext, UUID, UUID, String)` | void | - | Conflict 409 |
| `queueAutomatic(SessionContext, UUID)` | UUID | - | Conflict 409 |
| `withdrawVersion(SessionContext, UUID)` | void | - | - |

### DistributionDeliveryBlo / DistributionDeliveryBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/distribution/blo/DistributionDeliveryBlo.java`](../../core/src/main/java/com/ekl/core/distribution/blo/DistributionDeliveryBlo.java)
- 역할: Delivering one distribution, step by step.
- 주입받는 것: `DistributionDao`, `AuthorizationBlo`, `CommandBlo`, `OutboxDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next()` | Optional<DistributionWork> | - | - |
| `start(DistributionWork)` | Optional<List<DistributionRecipient>> | Locks the work and the distribution; empty when another worker took it or it is no longer ready. | Unavailable 503 |
| `readable(DistributionWork, DistributionRecipient)` | boolean | The recipient can read the version now (normal grant, not emergency access). | - |
| `deliverTo(DistributionWork, DistributionRecipient)` | void | - | - |
| `failRecipient(DistributionWork, DistributionRecipient, String)` | void | - | - |
| `finish(DistributionWork)` | void | - | - |
| `fail(DistributionWork, String)` | void | - | - |

### DistributionInboxBlo / DistributionInboxBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/distribution/blo/DistributionInboxBlo.java`](../../core/src/main/java/com/ekl/core/distribution/blo/DistributionInboxBlo.java)
- 주입받는 것: `DistributionInboxDao`, `AuthorizationBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `list(SessionContext, String, int)` | CursorPage<DistributionInbox.Item> | - | - |

## DAO

### DistributionDao / DistributionDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/distribution/dao/DistributionDao.java`](../../core/src/main/java/com/ekl/core/distribution/dao/DistributionDao.java)
- 역할: The owner of distributions and their targets, state transitions, receipts and deliveries.
- 주입받는 것: `JdbcClient`
- 소유 표: distribution.distributions
- Base: BaseDao
- [고유 SQL]: 7곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lockPublishedVersion(UUID, UUID)` | Optional<Long> | - | - |
| `withinApprovedDepartment(UUID, UUID, UUID)` | boolean | - | - |
| `create(UUID, UUID, UUID, String, boolean)` | void | - | - |
| `createAuto(UUID, UUID, UUID, String)` | void | - | - |
| `plannedAuto(UUID)` | Optional<UUID> | - | - |
| `addTarget(UUID, UUID, UUID)` | void | - | - |
| `addTarget(UUID, UUID, UUID, boolean, boolean)` | void | A target row with its rule: include sub-departments, or exclude this department and its sub-departments. | - |
| `departments(UUID)` | List<TargetDepartmentNode> | Active departments of the organization for choosing targets (names only, no people). | - |
| `enqueuePlan(UUID, UUID)` | void | - | - |
| `lock(UUID, UUID)` | Optional<LockedDistribution> | - | - |
| `canRetry(UUID)` | boolean | - | - |
| `bumpRevision(UUID, long)` | void | - | - |
| `lockReceipt(SessionContext, UUID)` | Optional<UUID> | - | - |
| `acknowledge(UUID, UUID)` | OffsetDateTime | - | - |
| `withdrawVersion(UUID, UUID, UUID)` | void | - | - |
| `expand(UUID, List<UUID>, boolean, List<UUID>)` | List<TargetDepartment> | Active departments of the roots (with active descendants when asked), minus excluded subtrees. | - |
| `members(UUID, List<UUID>)` | List<DistributionMember> | - | - |
| `versionClassification(UUID, UUID)` | Optional<Integer> | - | - |
| `nextReady()` | Optional<DistributionWork> | - | - |
| `lockReady(DistributionWork)` | boolean | - | - |
| `candidates(DistributionWork)` | List<DistributionRecipient> | - | - |
| `deliver(DistributionWork, DistributionRecipient)` | void | - | - |
| `finish(DistributionWork)` | void | - | - |
| `failRecipient(DistributionWork, DistributionRecipient, String)` | void | - | - |

### DistributionInboxDao / DistributionInboxDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/distribution/dao/DistributionInboxDao.java`](../../core/src/main/java/com/ekl/core/distribution/dao/DistributionInboxDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `page(SessionContext, ReadAccess, UUID, int)` | List<DistributionInbox.Item> | One inbox page the READ filter allows, by version id after after. | - |

## 작업자

### DistributionDeliveryScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/distribution/DistributionDeliveryScheduler.java`](../../core/src/main/java/com/ekl/core/distribution/DistributionDeliveryScheduler.java)
- 주입받는 것: `DistributionDeliveryService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `deliver()` | void | - | Unavailable 503 |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| DistributionMember | record |  |
| DistributionPlan | record | Manual distribution (design 3.8). |
| DistributionRecipient | record |  |
| DistributionSummary | record |  |
| DistributionWork | record |  |
| LockedDistribution | record |  |
| TargetDepartment | record |  |
| TargetDepartmentNode | record | A department that can be chosen as a distribution target, with its parent for the tree view. |
