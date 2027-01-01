# common-organization 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["DepartmentSuccessionController"]
  end
  subgraph Service["Service"]
    n1["DepartmentSuccessionService"]
  end
  subgraph BLO["BLO"]
    n2["DepartmentSuccessionBlo"]
  end
  subgraph DAO["DAO"]
    n3["DepartmentSuccessionDao"]
    n4["DirectoryDao"]
    n5["DirectoryQueryDao"]
  end
  subgraph other["다른 영역"]
    n6["AccessHandOverBlo"]
    n7["AclDao"]
    n8["AuditDao"]
    n9["AuthorizationBlo"]
    n10["CommandBlo"]
    n11["DocumentDao"]
    n12["FolderDao"]
    n13["LoginBlo"]
  end
  n2 --> n6
  n2 --> n7
  n2 --> n8
  n2 --> n9
  n2 --> n10
  n2 --> n3
  n2 --> n4
  n2 --> n11
  n2 --> n12
  n0 --> n1
  n1 --> n2
  n1 --> n13
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| Service | 1 |
| BLO | 1 |
| DAO | 3 |

## Controller

### DepartmentSuccessionController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/common/organization/controller/DepartmentSuccessionController.java`](../../core/src/main/java/com/ekl/common/organization/controller/DepartmentSuccessionController.java)
- 주입받는 것: `DepartmentSuccessionService`
- 기본 경로: `/api/v1/org-change-events`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/org-change-events` | list | - | DepartmentSuccessionDashboardResponse | - |
| POST `/api/v1/org-change-events` | create | DepartmentSuccessionCreateRequest | Map<String, UUID> | - |
| POST `/api/v1/org-change-events/{id}/{command:preview|apply|cancel}` | change | DepartmentSuccessionChangeRequest | DepartmentSuccessionEventResponse | - |
| POST `/api/v1/org-change-events/{id}/approvals` | approve | DepartmentSuccessionApprovalRequest | DepartmentSuccessionEventResponse | - |
| GET `/api/v1/org-change-events/{id}/manual-items` | items | - | List<DepartmentSuccessionItemResponse> | - |

## Service

### DepartmentSuccessionService / DepartmentSuccessionServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/organization/service/DepartmentSuccessionService.java`](../../core/src/main/java/com/ekl/common/organization/service/DepartmentSuccessionService.java)
- 주입받는 것: `DepartmentSuccessionBlo`, `LoginBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `list(RequestActor)` | DepartmentSuccession.Dashboard | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Forbidden 403 |
| `create(RequestActor, String, DepartmentSuccession.Create)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `preview(RequestActor, UUID, DepartmentSuccession.Change)` | DepartmentSuccession.Event | - | 규칙 (쓰기) | Conflict 409, Forbidden 403 |
| `approve(RequestActor, UUID, DepartmentSuccession.Approval)` | DepartmentSuccession.Event | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unprocessable 422 |
| `apply(RequestActor, UUID, DepartmentSuccession.Change)` | DepartmentSuccession.Event | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unavailable 503 |
| `cancel(RequestActor, UUID, DepartmentSuccession.Change)` | DepartmentSuccession.Event | - | 규칙 (쓰기) | Conflict 409, Forbidden 403 |
| `items(RequestActor, UUID)` | List<DepartmentSuccession.Item> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | NotFound 404 |

## BLO

### DepartmentSuccessionBlo / DepartmentSuccessionBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/organization/blo/DepartmentSuccessionBlo.java`](../../core/src/main/java/com/ekl/common/organization/blo/DepartmentSuccessionBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `DepartmentSuccessionDao`, `AclDao`, `FolderDao`, `DocumentDao`, `DirectoryDao`, `AuditDao`, `AccessHandOverBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `list(SessionContext)` | DepartmentSuccession.Dashboard | - | Forbidden 403 |
| `create(SessionContext, String, DepartmentSuccession.Create)` | CommandResult | - | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `preview(SessionContext, UUID, DepartmentSuccession.Change)` | DepartmentSuccession.Event | - | Conflict 409, Forbidden 403 |
| `approve(SessionContext, UUID, DepartmentSuccession.Approval)` | DepartmentSuccession.Event | - | Conflict 409, Forbidden 403, Unprocessable 422 |
| `apply(SessionContext, UUID, DepartmentSuccession.Change)` | DepartmentSuccession.Event | - | Conflict 409, Forbidden 403, Unavailable 503 |
| `cancel(SessionContext, UUID, DepartmentSuccession.Change)` | DepartmentSuccession.Event | - | Conflict 409, Forbidden 403 |
| `items(SessionContext, UUID)` | List<DepartmentSuccession.Item> | - | NotFound 404 |

## DAO

### DepartmentSuccessionDao / DepartmentSuccessionDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/organization/dao/DepartmentSuccessionDao.java`](../../core/src/main/java/com/ekl/common/organization/dao/DepartmentSuccessionDao.java)
- 역할: The owner of organization change events with their successions, approvals and succession items.
- 주입받는 것: `JdbcClient`
- 소유 표: iam.org_change_events
- Base: BaseDao
- [고유 SQL]: 3곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `departments(UUID)` | List<DepartmentSuccession.Department> | - | - |
| `events(UUID)` | List<DepartmentSuccession.Event> | - | - |
| `find(UUID, UUID)` | Optional<DepartmentSuccession.Event> | - | - |
| `eligible(UUID, UUID, UUID)` | boolean | - | - |
| `create(SessionContext, DepartmentSuccession.Create)` | UUID | - | - |
| `approvals(UUID)` | List<DepartmentSuccessionApproval> | - | - |
| `approve(SessionContext, UUID, String, String)` | void | - | - |
| `transition(SessionContext, UUID, String, Integer, Integer, String)` | void | - | - |
| `inEffect(UUID)` | boolean | - | - |
| `apply(SessionContext, DepartmentSuccession.Event)` | void | - | - |
| `transferred(UUID)` | List<UUID> | - | - |
| `items(UUID, UUID)` | List<DepartmentSuccession.Item> | - | - |

### DirectoryDao / DirectoryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/organization/dao/DirectoryDao.java`](../../core/src/main/java/com/ekl/common/organization/dao/DirectoryDao.java)
- 역할: The owner of principals and departments: principals made on demand, a department closed by succession.
- 주입받는 것: `JdbcClient`
- 소유 표: iam.principals
- Base: BaseDao
- [고유 SQL]: 3곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `departmentPrincipal(UUID, UUID)` | Optional<UUID> | - | - |
| `ensureDepartmentPrincipal(UUID, UUID)` | UUID | - | - |
| `userPrincipal(UUID, UUID)` | UUID | The account's USER principal, added when it has none yet. | - |
| `closeDepartment(UUID, UUID)` | void | The department ends now (abolished by an applied succession). | - |
| `setDuty(UUID, UUID, String)` | boolean | Sets what an active department of the organization does; false when there is no such department. | - |

### DirectoryQueryDao / DirectoryQueryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/organization/dao/DirectoryQueryDao.java`](../../core/src/main/java/com/ekl/common/organization/dao/DirectoryQueryDao.java)
- 역할: Reads of people and assignments that several workflows share (clearance, the person of an account).
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `assignmentClearance(UUID)` | Optional<Integer> | - | - |
| `accountClearance(UUID, UUID)` | Optional<Integer> | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| DepartmentSuccessionApproval | record |  |
| OrgChangeEvent | record | An organization change (department abolished with a successor) and where it stands. |
| Principal | record | Who a rule names: a user, a department, a group, a role or a service account. |
