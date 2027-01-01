# core-issue 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["IssueCollaborationController"]
    n1["IssueCommandController"]
    n2["IssueIntakeController"]
    n3["IssueWorkspaceController"]
  end
  subgraph flow["flow"]
    n4["IssueIntakeJobFlow"]
  end
  subgraph Service["Service"]
    n5["IssueCollaborationService"]
    n6["IssueIntakeJobService"]
    n7["IssueIntakeService"]
    n8["IssueService"]
  end
  subgraph BLO["BLO"]
    n9["IssueBlo"]
    n10["IssueCollaborationBlo"]
    n11["IssueCommandBlo"]
    n12["IssueIntakeBlo"]
    n13["IssueIntakeJobBlo"]
    n14["IssueWorkspaceBlo"]
  end
  subgraph DAO["DAO"]
    n15["IssueCollaborationDao"]
    n16["IssueDao"]
    n17["IssueIntakeDao"]
    n18["IssueIntakeJobDao"]
    n19["IssueWorkspaceDao"]
  end
  subgraph worker["작업자"]
    n20["IssueIntakeScheduler"]
  end
  subgraph other["다른 영역"]
    n21["AuditBlo"]
    n22["AuthorizationBlo"]
    n23["BlobDao"]
    n24["CommandBlo"]
    n25["OutboxDao"]
    n26["PolicyRegistrationBlo"]
  end
  n9 --> n16
  n10 --> n22
  n10 --> n24
  n10 --> n15
  n10 --> n16
  n0 --> n5
  n5 --> n10
  n11 --> n22
  n11 --> n24
  n11 --> n16
  n11 --> n26
  n1 --> n8
  n12 --> n22
  n12 --> n23
  n12 --> n24
  n12 --> n11
  n12 --> n16
  n12 --> n17
  n12 --> n26
  n2 --> n7
  n13 --> n16
  n13 --> n18
  n13 --> n25
  n4 --> n6
  n6 --> n13
  n20 --> n4
  n7 --> n12
  n8 --> n9
  n8 --> n11
  n8 --> n14
  n14 --> n21
  n14 --> n22
  n14 --> n19
  n3 --> n8
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 4 |
| flow | 1 |
| Service | 4 |
| BLO | 6 |
| DAO | 5 |
| 작업자 | 1 |

## Controller

### IssueCollaborationController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/issue/controller/IssueCollaborationController.java`](../../core/src/main/java/com/ekl/core/issue/controller/IssueCollaborationController.java)
- 주입받는 것: `IssueCollaborationService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/issues/{id}/department-tasks` | forIssue | - | IssueCollaborationTasksResponse | - |
| GET `/api/v1/department-tasks` | received | - | List<IssueCollaborationTaskResponse> | - |
| POST `/api/v1/issues/{id}/department-tasks` | request | IssueCollaborationRequest | Map<String, Object> | - |
| POST `/api/v1/department-tasks/{id}/{command:accept|start|complete|return|cancel|request}` | transition | IssueCollaborationTransitionRequest | Map<String, Object> | - |
| GET `/api/v1/department-tasks/{id}/records` | records | - | IssueCollaborationRecordsResponse | - |
| POST `/api/v1/department-tasks/{id}/opinions` | opinion | IssueCollaborationOpinionRequest | Map<String, UUID> | - |
| POST `/api/v1/department-tasks/{id}/actions` | action | IssueCollaborationActionRequest | Map<String, UUID> | - |
| POST `/api/v1/department-tasks/{id}/references` | reference | IssueCollaborationReferenceRequest | Map<String, UUID> | - |

### IssueCommandController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/issue/controller/IssueCommandController.java`](../../core/src/main/java/com/ekl/core/issue/controller/IssueCommandController.java)
- 주입받는 것: `IssueService`
- 기본 경로: `/api/v1/issues`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/issues/{id}/handler` | handlers | - | IssueChangeHandlerOptionsResponse | - |
| POST `/api/v1/issues/{id}/handler` | changeHandler | IssueChangeHandlerRequest | Map<String, Object> | - |
| PUT `/api/v1/issues/{id}/knowledge-setting` | setKnowledge | IssueChangeKnowledgeSettingRequest | Map<String, Object> | - |
| POST `/api/v1/issues/{id}/decisions` | decide | IssueChangeDecideRequest | Map<String, Object> | - |
| POST `/api/v1/issues/{id}/close` | close | IssueChangeCloseRequest | Map<String, Object> | - |
| POST `/api/v1/issues/{id}/links` | link | IssueChangeLinkRequest | Map<String, Object> | - |
| POST `/api/v1/issues/{id}/links/{link}/remove` | unlink | IssueChangeLinkRemovalRequest | Map<String, Object> | - |
| POST `/api/v1/issues/{id}/duplicate` | duplicate | IssueChangeDuplicateRequest | Map<String, Object> | - |

### IssueIntakeController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/issue/controller/IssueIntakeController.java`](../../core/src/main/java/com/ekl/core/issue/controller/IssueIntakeController.java)
- 주입받는 것: `IssueIntakeService`
- 기본 경로: `/api/v1/issues`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/issues/intake` | intake | IntakeChangeIntakeRequest | Map<String, Object> | - |
| POST `/api/v1/issues/import` | importCsv | - | IntakeChangeImportResultResponse | - |
| POST `/api/v1/issues/{id}/triage` | triage | IntakeChangeTriageRequest | Map<String, Object> | - |

### IssueWorkspaceController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/issue/controller/IssueWorkspaceController.java`](../../core/src/main/java/com/ekl/core/issue/controller/IssueWorkspaceController.java)
- 주입받는 것: `IssueService`
- 기본 경로: `/api/v1/issues`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/issues` | list | - | CursorPage<IssueWorkspaceRowResponse> | - |
| GET `/api/v1/issues/{id}` | detail | - | ResponseEntity<IssueWorkspaceDetailResponse> | - |
| GET `/api/v1/issues/{id}/raw` | raw | - | ResponseEntity<IssueWorkspaceRawResponse> | - |
| GET `/api/v1/issues/{id}/similar` | similar | - | ResponseEntity<List<IssueWorkspaceSimilarResponse>> | - |
| GET `/api/v1/issues/capabilities` | capabilities | - | IssueWorkspaceCapabilitiesResponse | - |

## flow

### IssueIntakeJobFlow / IssueIntakeJobFlowImpl

- 계층: flow
- 원본: [`core/src/main/java/com/ekl/core/issue/flow/IssueIntakeJobFlow.java`](../../core/src/main/java/com/ekl/core/issue/flow/IssueIntakeJobFlow.java)
- 역할: One VOC intake job: no transaction here; each database step is its own Service call.
- 주입받는 것: `IssueIntakeJobService`, `ObjectProvider<TriagePort>`, `ClusterPermits`, `ClusterSettings`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `processNext()` | boolean | False when there was no job. | - |

## Service

### IssueCollaborationService / IssueCollaborationServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/issue/service/IssueCollaborationService.java`](../../core/src/main/java/com/ekl/core/issue/service/IssueCollaborationService.java)
- 주입받는 것: `IssueCollaborationBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `forIssue(RequestActor, UUID)` | IssueCollaboration.Tasks | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | NotFound 404 |
| `received(RequestActor)` | List<IssueCollaboration.Task> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `request(RequestActor, UUID, String, IssueCollaboration.Request)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `transition(RequestActor, UUID, String, IssueCollaboration.Transition)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `records(RequestActor, UUID)` | IssueCollaboration.Records | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | NotFound 404 |
| `opinion(RequestActor, UUID, IssueCollaboration.Opinion)` | UUID | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `action(RequestActor, UUID, IssueCollaboration.Action)` | UUID | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |
| `reference(RequestActor, UUID, IssueCollaboration.Reference)` | UUID | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### IssueIntakeJobService / IssueIntakeJobServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/issue/service/IssueIntakeJobService.java`](../../core/src/main/java/com/ekl/core/issue/service/IssueIntakeJobService.java)
- 역할: The two database steps of a VOC intake job, each its own short transaction.
- 주입받는 것: `IssueIntakeJobBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `prepare()` | Optional<IssueIntakeJobPrepared> | Claims the next job and cleans its text; empty when there is none. | 규칙 (쓰기) | - |
| `complete(IssueIntakeJobWork, IssueIntakeJobOutcome)` | void | Saves the model's suggestion, or the rule result when the model gave none. | 규칙 (쓰기) | - |

### IssueIntakeService / IssueIntakeServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/issue/service/IssueIntakeService.java`](../../core/src/main/java/com/ekl/core/issue/service/IssueIntakeService.java)
- 주입받는 것: `IssueIntakeBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `intake(RequestActor, String, IntakeChange.Intake)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `intakeSynthetic(RequestActor, String, IntakeChange.Intake)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `importCsv(RequestActor, String, UUID, String)` | IntakeChange.ImportResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `triage(RequestActor, UUID, String, IntakeChange.Triage)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### IssueService / IssueServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/issue/service/IssueService.java`](../../core/src/main/java/com/ekl/core/issue/service/IssueService.java)
- 역할: The issue object's Service: the base reads (BaseService) and the issue's own commands and screens.
- 주입받는 것: `CurrentSession`, `IssueBlo`, `IssueWorkspaceBlo`, `IssueCommandBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `list(RequestActor, String, int)` | CursorPage<IssueWorkspace.Row> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `find(RequestActor, UUID)` | Optional<IssueWorkspace.Detail> | - | 있음 (isolation = REPEATABLE_READ) | - |
| `raw(RequestActor, UUID)` | Optional<IssueWorkspace.Raw> | - | 있음 (isolation = REPEATABLE_READ) | - |
| `capabilities(RequestActor)` | IssueWorkspace.Capabilities | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `similar(RequestActor, UUID)` | Optional<List<IssueWorkspace.Similar>> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `addLink(RequestActor, UUID, IssueChange.Link)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `removeLink(RequestActor, UUID, UUID, IssueChange.LinkRemoval)` | CommandResult | - | 규칙 (쓰기) | Forbidden 403, NotFound 404, Unavailable 503 |
| `closeDuplicate(RequestActor, UUID, String, IssueChange.Duplicate)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `handlerOptions(RequestActor, UUID)` | IssueChange.HandlerOptions | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Conflict 409, Forbidden 403, NotFound 404 |
| `changeHandler(RequestActor, UUID, IssueChange.Handler)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `setKnowledge(RequestActor, UUID, IssueChange.KnowledgeSetting)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `decide(RequestActor, UUID, IssueChange.Decide)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `close(RequestActor, UUID, String, IssueChange.Close)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |

## BLO

### IssueBlo / IssueBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/issue/blo/IssueBlo.java`](../../core/src/main/java/com/ekl/core/issue/blo/IssueBlo.java)
- 역할: The base reads of IssueSummary rows (the template does them; see BaseBloImpl).
- 주입받는 것: `IssueDao`, `ResourcePermissions`, `ReadAudit`

### IssueCollaborationBlo / IssueCollaborationBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/issue/blo/IssueCollaborationBlo.java`](../../core/src/main/java/com/ekl/core/issue/blo/IssueCollaborationBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `IssueDao`, `IssueCollaborationDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `forIssue(SessionContext, UUID)` | IssueCollaboration.Tasks | - | NotFound 404 |
| `received(SessionContext)` | List<IssueCollaboration.Task> | - | - |
| `request(SessionContext, UUID, String, IssueCollaboration.Request)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `transition(SessionContext, UUID, String, IssueCollaboration.Transition)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `records(SessionContext, UUID)` | IssueCollaboration.Records | - | NotFound 404 |
| `opinion(SessionContext, UUID, IssueCollaboration.Opinion)` | UUID | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `action(SessionContext, UUID, IssueCollaboration.Action)` | UUID | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |
| `reference(SessionContext, UUID, IssueCollaboration.Reference)` | UUID | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### IssueCommandBlo / IssueCommandBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/issue/blo/IssueCommandBlo.java`](../../core/src/main/java/com/ekl/core/issue/blo/IssueCommandBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `IssueDao`, `PolicyRegistrationBlo`, `KnowledgeReuse`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `confirmTriage(SessionContext, TriagedIssue, String)` | long | Triage is a state change of the same issue (ADR18). | Conflict 409, Unprocessable 422 |
| `addLink(SessionContext, UUID, IssueChange.Link)` | CommandResult | CR94: a link is visible and creatable only by people who can read both issues. | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `removeLink(SessionContext, UUID, UUID, IssueChange.LinkRemoval)` | CommandResult | - | Forbidden 403, NotFound 404, Unavailable 503 |
| `closeDuplicate(SessionContext, UUID, String, IssueChange.Duplicate)` | CommandResult | CR94: a duplicate close always records the DUPLICATE_OF link, before or after triage. | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `handlerOptions(SessionContext, UUID)` | IssueChange.HandlerOptions | - | Conflict 409, Forbidden 403, NotFound 404 |
| `changeHandler(SessionContext, UUID, IssueChange.Handler)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `setKnowledge(SessionContext, UUID, IssueChange.KnowledgeSetting)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `decide(SessionContext, UUID, IssueChange.Decide)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `close(SessionContext, UUID, String, IssueChange.Close)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |

### IssueIntakeBlo / IssueIntakeBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/issue/blo/IssueIntakeBlo.java`](../../core/src/main/java/com/ekl/core/issue/blo/IssueIntakeBlo.java)
- 주입받는 것: `AuthorizationBlo`, `PolicyRegistrationBlo`, `CommandBlo`, `BlobStore`, `IssueIntakeDao`, `IssueCommandBlo`, `IssueDao`, `BlobDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `intake(SessionContext, String, IntakeChange.Intake)` | CommandResult | - | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `intakeSynthetic(SessionContext, String, IntakeChange.Intake)` | CommandResult | Internal test intake into the SYNTHETIC demo dataset (design 1.10.3). | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `importCsv(SessionContext, String, UUID, String)` | IntakeChange.ImportResult | - | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `triage(SessionContext, UUID, String, IntakeChange.Triage)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### IssueIntakeJobBlo / IssueIntakeJobBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/issue/blo/IssueIntakeJobBlo.java`](../../core/src/main/java/com/ekl/core/issue/blo/IssueIntakeJobBlo.java)
- 역할: VOC intake job, the two database steps.
- 주입받는 것: `BlobStore`, `IssueIntakeJobDao`, `IssueDao`, `OutboxDao`, `ObjectProvider<TriagePort>`, `JsonMapper`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `prepare()` | Optional<IssueIntakeJobPrepared> | Empty: no job. | - |
| `complete(IssueIntakeJobWork, IssueIntakeJobOutcome)` | void | - | - |

### IssueWorkspaceBlo / IssueWorkspaceBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/issue/blo/IssueWorkspaceBlo.java`](../../core/src/main/java/com/ekl/core/issue/blo/IssueWorkspaceBlo.java)
- 역할: One issue from intake to close (ADR18).
- 주입받는 것: `IssueWorkspaceDao`, `AuthorizationBlo`, `AuditBlo`, `BlobStore`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `list(SessionContext, String, int)` | CursorPage<IssueWorkspace.Row> | - | - |
| `find(SessionContext, UUID)` | Optional<IssueWorkspace.Detail> | - | - |
| `raw(SessionContext, UUID)` | Optional<IssueWorkspace.Raw> | - | - |
| `similar(SessionContext, UUID)` | Optional<List<IssueWorkspace.Similar>> | Empty when the reader cannot read the issue itself. | - |
| `capabilities(SessionContext)` | IssueWorkspace.Capabilities | - | - |

## DAO

### IssueCollaborationDao / IssueCollaborationDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/issue/dao/IssueCollaborationDao.java`](../../core/src/main/java/com/ekl/core/issue/dao/IssueCollaborationDao.java)
- 역할: The owner of department tasks with their transitions, opinions and actions; task references go to IssueDao.
- 주입받는 것: `JdbcClient`
- 소유 표: casework.issue_department_tasks
- Base: BaseDao
- [고유 SQL]: 2곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `forIssue(UUID, UUID)` | List<IssueCollaboration.Task> | - | - |
| `received(SessionContext)` | List<IssueCollaboration.Task> | - | - |
| `find(UUID, UUID)` | Optional<IssueCollaboration.Task> | - | - |
| `recordContext(UUID, UUID)` | Optional<RecordContext> | - | - |
| `supportsCollaboration(UUID)` | boolean | - | - |
| `targetDepartments(UUID, UUID)` | List<IssueCollaboration.Department> | - | - |
| `create(SessionContext, UUID, UUID, IssueCollaboration.Request)` | UUID | - | Conflict 409 |
| `change(IssueCollaboration.Task, String, UUID, String)` | void | - | Conflict 409 |
| `addTransition(UUID, String, String, UUID, String)` | void | - | - |
| `addOpinion(IssueCollaboration.Task, UUID, IssueCollaboration.Opinion)` | UUID | - | - |
| `addAction(IssueCollaboration.Task, UUID, UUID, String)` | UUID | - | - |
| `entries(UUID)` | List<IssueCollaboration.Entry> | - | - |
| `references(UUID)` | List<ReferenceRow> | - | - |

### IssueDao / IssueDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/issue/dao/IssueDao.java`](../../core/src/main/java/com/ekl/core/issue/dao/IssueDao.java)
- 역할: The owner of issues and their child tables (assignments, state transitions, links, decisions, outcomes and references).
- 주입받는 것: `JdbcClient`
- 소유 표: casework.issues
- Base: BaseDao
- [고유 SQL]: 10곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `handlerInDepartment(UUID, UUID, UUID)` | boolean | - | - |
| `confirmTriage(SessionContext, TriagedIssue, String)` | void | - | Conflict 409 |
| `linkTarget(UUID, UUID)` | Optional<LinkTarget> | - | - |
| `activeLink(UUID, UUID, String)` | boolean | - | - |
| `addLink(SessionContext, UUID, UUID, String, String)` | UUID | - | - |
| `removableLink(UUID, UUID, UUID)` | Optional<UUID> | - | - |
| `removeLink(UUID, UUID, String)` | void | - | - |
| `closeDuplicate(UUID, String, long, UUID, String)` | void | - | Conflict 409 |
| `setKnowledge(UUID, long, boolean, UUID)` | void | - | - |
| `handlerSession(UUID, UUID, UUID)` | Optional<SessionContext> | - | - |
| `lock(UUID, UUID)` | Optional<LockedIssue> | - | - |
| `handlerContext(UUID, UUID)` | Optional<HandlerContext> | - | - |
| `handlers(UUID, UUID)` | List<IssueChange.HandlerOption> | - | - |
| `changeHandler(UUID, UUID, UUID, String)` | void | - | - |
| `validAnalysis(UUID, UUID)` | boolean | - | - |
| `unfinishedTasks(UUID)` | boolean | - | - |
| `addDecision(UUID, UUID, UUID, UUID, String, String)` | UUID | - | - |
| `recordDecision(UUID, LockedIssue, UUID, UUID)` | void | - | - |
| `addOutcome(UUID, UUID, IssueChange.Outcome)` | void | - | - |
| `publishedSource(UUID, IssueChange.Reference)` | Optional<PublishedSource> | - | - |
| `readablePublishedSource(UUID, IssueChange.Reference)` | Optional<PublishedSource> | - | - |
| `recordReference(UUID, UUID, UUID, IssueChange.Reference, PublishedSource)` | void | - | - |
| `close(UUID, LockedIssue, UUID, UUID, String, String, boolean)` | void | - | - |
| `resetFailedVoiceIntake(UUID)` | boolean | A voice intake whose personal data check failed goes back to RECEIVED for another check. | - |
| `lockVoiceInput(UUID)` | Optional<IssueIntakeJobInput> | - | - |
| `lockVoiceForSuggestion(UUID)` | boolean | Locks the issue while its suggestion is written; empty when it left the intake states meanwhile. | - |
| `voiceCleaned(UUID, String, String)` | void | The version moves once, when the cleaned text first appears; a retried job writes the same text again. | - |
| `voiceAnalyzed(UUID, String)` | void | Only the state moves: the cleaned text a reader saw at this version is unchanged. | - |
| `quarantineVoice(UUID, String)` | void | - | - |
| `lockClosedCase(UUID, UUID)` | Optional<ClosedCase> | - | - |
| `knowledgeRequested(UUID, UUID)` | void | - | - |
| `requireApplicability(UUID, String)` | void | - | - |
| `addNoActionOutcome(ClosedCase, String)` | UUID | - | - |
| `lockVoice(UUID, UUID)` | Optional<LockedVoice> | - | - |
| `createVoice(SessionContext, UUID, UUID, String, String, byte[], IntakeChange.Intake, String, UUID)` | void | A received VOC (state RECEIVED, PII pending) pointing at its raw text file and source dataset. | - |
| `addTaskReference(IssueCollaboration.Task, UUID, IssueCollaboration.Reference, byte[])` | UUID | - | Conflict 409 |
| `verifyOutcome(UUID, UUID)` | void | - | - |
| `clearKnowledgeRequests(UUID)` | List<UUID> | Issues whose knowledge draft is this version no longer ask for knowledge (the draft was rejected). | - |

### IssueIntakeDao / IssueIntakeDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/issue/dao/IssueIntakeDao.java`](../../core/src/main/java/com/ekl/core/issue/dao/IssueIntakeDao.java)
- 역할: The owner of source datasets and the provenance of each received VOC; the VOC itself is written by IssueDao.
- 주입받는 것: `JdbcClient`
- 소유 표: intake.source_datasets
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `primaryDepartment(SessionContext)` | Optional<UUID> | - | - |
| `validCustomer(UUID, UUID)` | boolean | - | - |
| `duplicate(UUID, byte[], String, String)` | Optional<UUID> | - | - |
| `dataset(UUID, String, boolean)` | UUID | The dataset VOCs of this channel belong to, added on first use. | - |
| `provenance(UUID, UUID, String)` | void | - | - |

### IssueIntakeJobDao / IssueIntakeJobDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/issue/dao/IssueIntakeJobDao.java`](../../core/src/main/java/com/ekl/core/issue/dao/IssueIntakeJobDao.java)
- 역할: The owner of AI analysis results; the voice intake job and the knowledge draft job both write them here.
- 주입받는 것: `JdbcClient`
- 소유 표: casework.ai_analyses
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `knowledgeDraftAnalysis(UUID, UUID, String, String, String, String, String)` | UUID | Appends a KNOWLEDGE_DRAFT result (the AI original or the failure) and returns its id. | - |
| `activeTriagePrompt(UUID)` | Optional<String> | - | - |
| `departments(UUID, int)` | List<IssueIntakeJobDepartment> | - | - |
| `referenceCandidates(UUID, List<String>, int)` | List<IssueIntakeJobReference> | Published knowledge the whole organization may read (sharing ORGANIZATION, lowest classification, not blocked), matched on any of the terms. | - |
| `analysis(OutboxLease, IssueIntakeJobAnalysis)` | void | - | - |

### IssueWorkspaceDao / IssueWorkspaceDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/issue/dao/IssueWorkspaceDao.java`](../../core/src/main/java/com/ekl/core/issue/dao/IssueWorkspaceDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `page(UUID, ReadAccess, UUID, int)` | List<IssueWorkspace.Row> | One list page the READ filter allows, by id after after. | - |
| `findDetail(ResourceReadScope)` | Optional<DetailRow> | - | - |
| `links(UUID, UUID)` | List<IssueWorkspace.Link> | Active links of the issue in both directions, before the reader filter. | - |
| `rawInput(ResourceReadScope)` | Optional<RawInput> | - | - |
| `similarPool(UUID, UUID, int)` | List<SimilarInput> | Recent cleaned issues of the organization except this one, before the reader filter. | - |
| `knowledgeTitles(UUID, List<UUID>)` | List<IssueWorkspace.Reference> | Titles of published knowledge versions, for references the reader may open. | - |

## 작업자

### IssueIntakeScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/issue/IssueIntakeScheduler.java`](../../core/src/main/java/com/ekl/core/issue/IssueIntakeScheduler.java)
- 주입받는 것: `IssueIntakeJobFlow`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AiAnalysis | record | One AI result for an issue (classification, knowledge draft), kept even when the call failed. |
| ClosedCase | record |  |
| DetailRow | record |  |
| HandlerContext | record |  |
| IssueDepartmentTask | record | A department task of an issue; its permission is the issue's. |
| IssueIntakeJobAnalysis | record | One suggestion row of casework.ai_analyses (task CLASSIFY). |
| IssueIntakeJobDepartment | record |  |
| IssueIntakeJobInput | record |  |
| IssueIntakeJobOutcome | record | Either the model's suggestion or why there is none. |
| IssueIntakeJobPrepared | record | Empty work: the job finished in the preparing step (quarantined, rule only, input gone). |
| IssueIntakeJobReference | record |  |
| IssueIntakeJobRule | record | Type, urgency and main department by the keyword rule: what a person sees when no model answered. |
| IssueIntakeJobWork | record | One VOC job ready for the model: the cleaned text, the rule result, the gated prompt and the candidates. |
| IssueSummary | record |  |
| KnowledgeReuse | interface | Records that a closed issue reused a knowledge version (implemented by the knowledge DAO). |
| LinkTarget | record |  |
| LockedIssue | record |  |
| LockedVoice | record |  |
| PublishedSource | record |  |
| RawInput | record |  |
| RecordContext | record |  |
| ReferenceRow | record |  |
| SimilarInput | record |  |
| SourceDataset | record | Where received VOCs come from (internal intake, CSV, synthetic demo) and what they may be used for. |
| TriagedIssue | record | Values a triage officer confirmed on an issue (ADR18: triage changes the issue's state, it creates nothing). |
