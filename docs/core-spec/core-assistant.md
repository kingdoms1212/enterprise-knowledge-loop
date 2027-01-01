# core-assistant 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["AssistantController"]
  end
  subgraph flow["flow"]
    n1["AssistantFlow"]
  end
  subgraph Service["Service"]
    n2["AssistantService"]
  end
  subgraph BLO["BLO"]
    n3["AssistantBlo"]
    n4["AssistantHistory"]
  end
  subgraph DAO["DAO"]
    n5["AssistantDao"]
  end
  subgraph other["다른 영역"]
    n6["AuditDao"]
    n7["AuthorizationBlo"]
    n8["DocumentQueryService"]
    n9["IssueCommandBlo"]
    n10["IssueIntakeBlo"]
    n11["IssueService"]
    n12["IssueWorkspaceBlo"]
  end
  n3 --> n5
  n3 --> n4
  n3 --> n6
  n3 --> n7
  n0 --> n1
  n0 --> n2
  n1 --> n2
  n1 --> n8
  n1 --> n11
  n4 --> n5
  n4 --> n7
  n2 --> n3
  n2 --> n9
  n2 --> n10
  n2 --> n12
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| flow | 1 |
| Service | 1 |
| BLO | 2 |
| DAO | 1 |

## Controller

### AssistantController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/assistant/controller/AssistantController.java`](../../core/src/main/java/com/ekl/core/assistant/controller/AssistantController.java)
- 역할: Runs, steps and proposals of the VOC assistant.
- 주입받는 것: `AssistantFlow`, `AssistantService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/issues/{id}/assistant-runs` | run | - | AssistantRunResponse | - |
| GET `/api/v1/issues/{id}/assistant-runs` | runs | - | AssistantRunsResponse | - |
| POST `/api/v1/assistant-proposals/{id}/approve` | approve | - | ResponseEntity<AssistantDecidedResponse> | - |
| POST `/api/v1/assistant-proposals/{id}/reject` | reject | AssistantRejectRequest | AssistantDecidedResponse | - |

## flow

### AssistantFlow / AssistantFlowImpl

- 계층: flow
- 원본: [`core/src/main/java/com/ekl/core/assistant/flow/AssistantFlow.java`](../../core/src/main/java/com/ekl/core/assistant/flow/AssistantFlow.java)
- 역할: One assistant run: no transaction here; each database phase and each tool is its own Service call.
- 주입받는 것: `AssistantService`, `IssueService`, `DocumentQueryFlow`, `DocumentQueryService`, `ObjectProvider<AssistantPort>`, `RateLimiter`, `boolean`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `run(RequestActor, UUID)` | Assistant.Run | Runs the assistant on an issue to the end (at most six steps) and returns the run with its proposal. | BadRequest 400, Conflict 409, Forbidden 403, NotFound 404, RateLimited 429, Unavailable 503 |

## Service

### AssistantService / AssistantServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/assistant/service/AssistantService.java`](../../core/src/main/java/com/ekl/core/assistant/service/AssistantService.java)
- 역할: The database phases of an assistant run, each its own short transaction; the flow (AssistantFlow) runs them with the model and tool calls between them.
- 주입받는 것: `AssistantBlo`, `CurrentSession`, `IssueWorkspaceBlo`, `IssueCommandBlo`, `IssueIntakeBlo`, `boolean`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `begin(RequestActor, UUID)` | AssistantRunProgress | Checks the issue and the runner and stores a RUNNING run. | 있음 (isolation = READ_COMMITTED) | Conflict 409, Forbidden 403, NotFound 404 |
| `unchanged(RequestActor, AssistantRunProgress)` | String | Null while the runner's session and the organization's permissions are what they were at the start. | 있음 (isolation = READ_COMMITTED) | - |
| `record(AssistantRunProgress, String, String, String, String, List<Assistant.Result>, List<String>, int)` | void | Stores one step. | 있음 (isolation = READ_COMMITTED) | - |
| `conclude(AssistantRunProgress, String, String, AssistantPort.Proposal)` | Assistant.Run | Ends the run (proposal when valid, final state, audit record) and returns it as the runner sees it. | 있음 (isolation = READ_COMMITTED) | NotFound 404 |
| `runs(RequestActor, UUID)` | Assistant.Runs | - | 있음 (isolation = READ_COMMITTED) | NotFound 404 |
| `approve(RequestActor, UUID, Assistant.Approve)` | Assistant.Decided | - | 있음 (isolation = READ_COMMITTED) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `reject(RequestActor, UUID, Assistant.Reject)` | Assistant.Decided | - | 있음 (isolation = READ_COMMITTED) | NotFound 404 |

## BLO

### AssistantBlo / AssistantBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/assistant/blo/AssistantBlo.java`](../../core/src/main/java/com/ekl/core/assistant/blo/AssistantBlo.java)
- 역할: The database phases of one run, a small state machine the flow drives (R60, review/agent/2026-12-28-voc-assistant-risk-review.md): begin (tx) → [unchanged (tx) → model and tool (flow, no tx) → record (tx)] at most AssistantText.MAX_STEPS times → conclude (tx).
- 주입받는 것: `AuthorizationBlo`, `AssistantDao`, `AssistantHistory`, `JsonMapper`, `String`, `Duration`, `boolean`, `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `begin(RequestActor, SessionContext, UUID, Optional<IssueWorkspace.Detail>)` | AssistantRunProgress | Checks the issue (read by the Service as the runner) and the runner, then stores a RUNNING run (tx). | Conflict 409, Forbidden 403, NotFound 404 |
| `unchanged(AssistantRunProgress, SessionCheck)` | String | Null while the runner's session and the organization's permissions are what they were at the start (tx). | - |
| `record(AssistantRunProgress, String, String, String, String, List<Assistant.Result>, List<String>, int)` | void | Stores one step (tx). | - |
| `conclude(AssistantRunProgress, String, String, AssistantPort.Proposal)` | void | Ends the run: stores the proposal when there is a valid one, the final state and the audit record (tx). | - |
| `runs(SessionContext, UUID, boolean)` | Assistant.Runs | This person's runs on the issue, every title checked again against what they can read now (tx). | - |
| `owned(SessionContext, UUID)` | ProposalRow | A proposal of a run this person started, still open, locked; anyone else's is not found. | Conflict 409, NotFound 404 |
| `approval(SessionContext, ProposalRow, Assistant.Approve, IssueWorkspace.Detail)` | AssistantApproval | The business change the approval asks for, or the proposal marked STALE when the issue changed (tx). | Conflict 409, Unprocessable 422 |
| `approved(SessionContext, AssistantApproval)` | Assistant.Decided | Marks an approved proposal and records the decision (tx). | - |
| `rejection(SessionContext, UUID, Assistant.Reject)` | AssistantRejection | Checks the reason and the proposal (locked) before the Service checks the issue is still readable. | - |
| `rejected(SessionContext, AssistantRejection)` | Assistant.Decided | - | - |

### AssistantHistory / AssistantHistoryImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/assistant/blo/AssistantHistory.java`](../../core/src/main/java/com/ekl/core/assistant/blo/AssistantHistory.java)
- 역할: This person's runs on an issue, as stored, with every title checked against what they can read now.
- 주입받는 것: `AuthorizationBlo`, `AssistantDao`, `JsonMapper`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `runs(SessionContext, UUID, boolean)` | Assistant.Runs | - | - |
| `map(String)` | Map<String, Object> | - | - |

## DAO

### AssistantDao / AssistantDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/assistant/dao/AssistantDao.java`](../../core/src/main/java/com/ekl/core/assistant/dao/AssistantDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: ops.assistant_runs
- Base: BaseDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `policyEpoch(UUID)` | long | - | - |
| `departments(UUID, int)` | List<AssistantDepartment> | - | - |
| `abandonStale(UUID, UUID, Duration)` | void | Marks this person's runs on the issue that have been RUNNING longer than age as abandoned. | - |
| `start(UUID, SessionContext, UUID, long, long, String)` | boolean | False when this person already has a run going on the issue. | - |
| `addStep(UUID, StepRow)` | void | - | - |
| `finish(UUID, String, String, int, String)` | void | - | - |
| `addProposal(UUID, UUID, SessionContext, UUID, String, String, String, String, String, long)` | void | - | - |
| `runs(UUID, UUID, int)` | List<RunRow> | - | - |
| `steps(UUID)` | List<StepRow> | - | - |
| `proposalOfRun(UUID)` | Optional<ProposalRow> | - | - |
| `lockProposal(UUID, UUID)` | Optional<ProposalRow> | - | - |
| `decide(UUID, String, UUID, String)` | void | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AssistantApproval | record | A proposal the approver may act on, and the business change it asks for (null when it went STALE). |
| AssistantAsked | record | What the model answered for one step, or why it could not. |
| AssistantCandidateDepartment | record | A department the model may suggest in this run: its key maps to this id and name. |
| AssistantDepartment | record |  |
| AssistantRejection | record | A proposal to reject and the reason, checked. |
| AssistantRun | record | One assistant run; only its starter sees it, so READ does not filter it. |
| AssistantTools | interface | The tools a run may use, run by the Service as the runner: each reads with the runner's own session and checks permissions in its own short transaction. |
| AssistantUsed | record | A tool that ran: the step to record, and a reason to stop the run (null to go on). |
| ProposalRow | record |  |
| RunRow | record |  |
| StepRow | record | One stored step; results is the JSON array as text. |
