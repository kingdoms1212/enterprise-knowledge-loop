# core-assistant 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["AssistantController"]
  end
  subgraph Service["Service"]
    n1["AssistantService"]
  end
  subgraph BLO["BLO"]
    n2["AssistantBlo"]
    n3["AssistantHistory"]
    n4["AssistantTools"]
  end
  subgraph DAO["DAO"]
    n5["AssistantDao"]
  end
  subgraph other["다른 영역"]
    n6["AuditDao"]
    n7["AuthorizationBlo"]
    n8["CommandBlo"]
    n9["DocumentQueryBlo"]
    n10["IssueCommandBlo"]
    n11["IssueIntakeBlo"]
    n12["IssueWorkspaceBlo"]
  end
  n2 --> n5
  n2 --> n3
  n2 --> n6
  n2 --> n7
  n0 --> n1
  n3 --> n5
  n3 --> n7
  n1 --> n2
  n1 --> n8
  n1 --> n9
  n1 --> n10
  n1 --> n11
  n1 --> n12
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| Service | 1 |
| BLO | 3 |
| DAO | 1 |

## Controller

### AssistantController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/assistant/controller/AssistantController.java`](../../core/src/main/java/com/ekl/core/assistant/controller/AssistantController.java)
- 역할: Runs, steps and proposals of the VOC assistant.
- 주입받는 것: `AssistantService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/issues/{id}/assistant-runs` | run | - | AssistantRunResponse | - |
| GET `/api/v1/issues/{id}/assistant-runs` | runs | - | AssistantRunsResponse | - |
| POST `/api/v1/assistant-proposals/{id}/approve` | approve | - | ResponseEntity<AssistantDecidedResponse> | - |
| POST `/api/v1/assistant-proposals/{id}/reject` | reject | AssistantRejectRequest | AssistantDecidedResponse | - |

## Service

### AssistantService / AssistantServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/assistant/service/AssistantService.java`](../../core/src/main/java/com/ekl/core/assistant/service/AssistantService.java)
- 역할: The loop lives here, not in the AI service: the AI service only names the next step, so it never needs to call Core on anyone's behalf.
- 주입받는 것: `AssistantBlo`, `CurrentSession`, `IssueWorkspaceBlo`, `IssueCommandBlo`, `IssueIntakeBlo`, `DocumentQueryBlo`, `CommandBlo`, `RateLimiter`, `PlatformTransactionManager`, `boolean`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `run(RequestActor, UUID)` | Assistant.Run | Runs the assistant on an issue to the end (at most six steps) and returns the run with its proposal. | 없음 | BadRequest 400, Conflict 409, Forbidden 403, NotFound 404, RateLimited 429, Unavailable 503 |
| `runs(RequestActor, UUID)` | Assistant.Runs | - | 없음 | NotFound 404 |
| `approve(RequestActor, UUID, Assistant.Approve)` | Assistant.Decided | - | 없음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `reject(RequestActor, UUID, Assistant.Reject)` | Assistant.Decided | - | 없음 | NotFound 404 |

## BLO

### AssistantBlo / AssistantBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/assistant/blo/AssistantBlo.java`](../../core/src/main/java/com/ekl/core/assistant/blo/AssistantBlo.java)
- 역할: One run is a small state machine the service drives (R60, review/agent/2026-12-28-voc-assistant-risk-review.md): begin (tx) → [unchanged → ask (model, no tx) → use (tool as the runner) → record (tx)] at most MAX_STEPS times → conclude (tx).
- 주입받는 것: `AuthorizationBlo`, `AssistantDao`, `AssistantHistory`, `ObjectProvider<AssistantPort>`, `JsonMapper`, `String`, `Duration`, `boolean`, `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `begin(RequestActor, SessionContext, UUID, Optional<IssueWorkspace.Detail>)` | AssistantRunProgress | Checks the issue (read by the Service as the runner) and the runner, then stores a RUNNING run (tx). | Conflict 409, Forbidden 403, NotFound 404 |
| `unchanged(AssistantRunProgress, SessionCheck)` | String | Null while the runner's session and the organization's permissions are what they were at the start (tx). | - |
| `ask(AssistantRunProgress)` | AssistantAsked | Asks the model for the next step with no transaction, lock or connection held. | - |
| `repeats(AssistantRunProgress, AssistantPort.Step)` | boolean | True when the model asks for a call it already made. | - |
| `use(AssistantRunProgress, AssistantPort.Step, AssistantTools)` | AssistantUsed | Runs one read-only tool as the runner; each service it calls checks permissions in its own short transaction. | - |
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

### AssistantTools

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/assistant/blo/AssistantTools.java`](../../core/src/main/java/com/ekl/core/assistant/blo/AssistantTools.java)
- 역할: The tools a run may use, run by the Service as the runner: each reads with the runner's own session and checks permissions in its own short transaction.

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `search(String, int)` | List<DocumentQuery.Found> | - | - |
| `related(UUID, String, int)` | List<DocumentQuery.Found> | - | - |
| `similar(UUID)` | Optional<List<IssueWorkspace.Similar>> | - | - |
| `open(UUID)` | Optional<IssueWorkspace.Detail> | - | - |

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
| AssistantDepartment | record |  |
| AssistantRejection | record | A proposal to reject and the reason, checked. |
| AssistantRun | record | One assistant run; only its starter sees it, so READ does not filter it. |
| AssistantUsed | record | A tool that ran: the step to record, and a reason to stop the run (null to go on). |
| ProposalRow | record |  |
| RunRow | record |  |
| StepRow | record | One stored step; results is the JSON array as text. |
