# core-knowledge 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["IssueKnowledgeController"]
    n1["KnowledgeCommandController"]
    n2["KnowledgeDraftController"]
    n3["KnowledgeFollowUpController"]
    n4["KnowledgeReviewController"]
    n5["KnowledgeWorkspaceController"]
  end
  subgraph Service["Service"]
    n6["IssueKnowledgeService"]
    n7["KnowledgeCommandService"]
    n8["KnowledgeDraftService"]
    n9["KnowledgeFollowUpService"]
    n10["KnowledgeReviewService"]
    n11["KnowledgeWorkspaceService"]
  end
  subgraph BLO["BLO"]
    n12["IssueKnowledgeBlo"]
    n13["KnowledgeBlo"]
    n14["KnowledgeCommandBlo"]
    n15["KnowledgeDraftBlo"]
    n16["KnowledgeFollowUpBlo"]
    n17["KnowledgeReviewBlo"]
    n18["KnowledgeRevisionBlo"]
    n19["KnowledgeWorkspaceBlo"]
  end
  subgraph DAO["DAO"]
    n20["IssueKnowledgeDao"]
    n21["KnowledgeDao"]
    n22["KnowledgeDraftDao"]
    n23["KnowledgeFollowUpDao"]
    n24["KnowledgeReviewDao"]
    n25["KnowledgeRevisionDao"]
    n26["KnowledgeWorkspaceDao"]
  end
  subgraph worker["작업자"]
    n27["IssueKnowledgeDraftScheduler"]
    n28["KnowledgeCandidateScheduler"]
  end
  subgraph other["다른 영역"]
    n29["AuditBlo"]
    n30["AuditDao"]
    n31["AuthorizationBlo"]
    n32["CommandBlo"]
    n33["DistributionCommandBlo"]
    n34["IssueDao"]
    n35["IssueIntakeJobDao"]
    n36["OutboxDao"]
    n37["PolicyGraphBlo"]
    n38["PolicyGraphDao"]
    n39["PolicyRegistrationBlo"]
  end
  n12 --> n31
  n12 --> n32
  n12 --> n34
  n12 --> n35
  n12 --> n20
  n12 --> n21
  n12 --> n22
  n12 --> n36
  n12 --> n37
  n12 --> n38
  n12 --> n39
  n0 --> n6
  n27 --> n6
  n6 --> n12
  n13 --> n21
  n28 --> n9
  n14 --> n29
  n14 --> n31
  n14 --> n32
  n14 --> n33
  n14 --> n21
  n14 --> n22
  n14 --> n37
  n14 --> n38
  n1 --> n7
  n7 --> n14
  n15 --> n31
  n15 --> n32
  n15 --> n21
  n15 --> n22
  n15 --> n18
  n15 --> n37
  n15 --> n38
  n15 --> n39
  n2 --> n8
  n8 --> n15
  n16 --> n30
  n16 --> n31
  n16 --> n32
  n16 --> n21
  n16 --> n23
  n16 --> n18
  n3 --> n9
  n9 --> n16
  n17 --> n30
  n17 --> n31
  n17 --> n32
  n17 --> n33
  n17 --> n34
  n17 --> n21
  n17 --> n24
  n17 --> n26
  n4 --> n10
  n10 --> n32
  n10 --> n17
  n18 --> n30
  n18 --> n31
  n18 --> n21
  n18 --> n25
  n18 --> n37
  n18 --> n38
  n18 --> n39
  n19 --> n29
  n19 --> n31
  n19 --> n17
  n19 --> n26
  n5 --> n11
  n11 --> n32
  n11 --> n19
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 6 |
| Service | 6 |
| BLO | 8 |
| DAO | 7 |
| 작업자 | 2 |

## Controller

### IssueKnowledgeController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/knowledge/controller/IssueKnowledgeController.java`](../../core/src/main/java/com/ekl/core/knowledge/controller/IssueKnowledgeController.java)
- 주입받는 것: `IssueKnowledgeService`
- 기본 경로: `/`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/issues/{id}/knowledge-drafts` | create | IssueKnowledgeRequest | NewKnowledgeCreatedResponse | - |

### KnowledgeCommandController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeCommandController.java`](../../core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeCommandController.java)
- 주입받는 것: `KnowledgeCommandService`
- 기본 경로: `/api/v1/knowledge`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| PATCH `/api/v1/knowledge/{id}/versions/{version}` | editDraft | KnowledgeDraftEditRequest | Map<String, Object> | - |
| POST `/api/v1/knowledge/{id}/versions/{version}/sources` | addSource | KnowledgeSourceChangeRequest | Map<String, Object> | - |
| POST `/api/v1/knowledge/{id}/versions/{version}/sources/{source}/remove` | removeSource | Map<String | Map<String, Object> | - |
| POST `/api/v1/knowledge/{id}/versions/{version}/retire` | retire | KnowledgeRetirementRequest | Map<String, Object> | - |

### KnowledgeDraftController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeDraftController.java`](../../core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeDraftController.java)
- 주입받는 것: `KnowledgeDraftService`
- 기본 경로: `/api/v1/knowledge`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/knowledge` | create | NewKnowledgeRequest | Map<String, Object> | - |
| POST `/api/v1/knowledge/{id}/versions/{version}/revise` | revise | - | Map<String, Object> | - |

### KnowledgeFollowUpController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeFollowUpController.java`](../../core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeFollowUpController.java)
- 주입받는 것: `KnowledgeFollowUpService`
- 기본 경로: `/`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/knowledge-candidates` | candidates | - | List<KnowledgeFollowUpCandidateResponse> | - |
| POST `/api/v1/knowledge-candidates/{id}/promote` | promote | KnowledgeFollowUpPromoteRequest | KnowledgeFollowUpPromotedResponse | - |
| POST `/api/v1/knowledge-candidates/{id}/dismiss` | dismiss | KnowledgeFollowUpDismissRequest | Map<String, Object> | - |
| GET `/api/v1/knowledge/review-due` | reviewDue | - | List<KnowledgeFollowUpReviewDueResponse> | - |
| POST `/api/v1/knowledge/{knowledge}/versions/{version}/review-complete` | completeReview | KnowledgeFollowUpReviewCompleteRequest | Map<String, Object> | - |

### KnowledgeReviewController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeReviewController.java`](../../core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeReviewController.java)
- 주입받는 것: `KnowledgeReviewService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/knowledge/{knowledge}/versions/{version}/submit` | submit | KnowledgeReviewSubmitRequest | Map<String, UUID> | - |
| POST `/api/v1/knowledge/{knowledge}/versions/{version}/withdraw` | withdraw | KnowledgeReviewSubmitRequest | Map<String, Object> | - |
| POST `/api/v1/approval-steps/{step}/decision` | decide | KnowledgeReviewDecisionRequest | ResponseEntity<Map<String, Object>> | - |

### KnowledgeWorkspaceController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeWorkspaceController.java`](../../core/src/main/java/com/ekl/core/knowledge/controller/KnowledgeWorkspaceController.java)
- 주입받는 것: `KnowledgeWorkspaceService`
- 기본 경로: `/api/v1/knowledge`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/knowledge/drafts` | drafts | - | CursorPage<KnowledgeWorkspaceRowResponse> | - |
| GET `/api/v1/knowledge/versions/{version}` | detail | - | KnowledgeWorkspaceDetailResponse | - |
| GET `/api/v1/knowledge/reviews` | reviews | - | CursorPage<KnowledgeWorkspaceRowResponse> | - |

## Service

### IssueKnowledgeService / IssueKnowledgeServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/knowledge/service/IssueKnowledgeService.java`](../../core/src/main/java/com/ekl/core/knowledge/service/IssueKnowledgeService.java)
- 주입받는 것: `IssueKnowledgeBlo`, `PlatformTransactionManager`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `create(RequestActor, UUID, String, IssueKnowledge)` | NewKnowledge.Created | One transaction like the other commands; this Service opens its own (short-transaction Services never mix). | 없음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `processNext()` | boolean | [S073] Makes the next draft the AI knowledge setting asked for at close time: the claim, the checks and the model call each apart, the model call with no transaction. | 없음 | Conflict 409, Unavailable 503, Unprocessable 422 |

### KnowledgeCommandService / KnowledgeCommandServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/knowledge/service/KnowledgeCommandService.java`](../../core/src/main/java/com/ekl/core/knowledge/service/KnowledgeCommandService.java)
- 주입받는 것: `KnowledgeCommandBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `editDraft(RequestActor, UUID, UUID, KnowledgeDraftEdit)` | CommandResult | - | 있음 | Conflict 409, NotFound 404 |
| `addSource(RequestActor, UUID, UUID, KnowledgeSourceChange)` | CommandResult | - | 없음 | Conflict 409, NotFound 404, Unprocessable 422 |
| `removeSource(RequestActor, UUID, UUID, UUID, Long)` | CommandResult | - | 없음 | Conflict 409, NotFound 404, Unprocessable 422 |
| `retire(RequestActor, UUID, UUID, KnowledgeRetirement)` | CommandResult | - | 있음 | Conflict 409, NotFound 404, Unavailable 503 |

### KnowledgeDraftService / KnowledgeDraftServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/knowledge/service/KnowledgeDraftService.java`](../../core/src/main/java/com/ekl/core/knowledge/service/KnowledgeDraftService.java)
- 주입받는 것: `KnowledgeDraftBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `create(RequestActor, String, NewKnowledge)` | NewKnowledge.Created | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `revise(RequestActor, UUID, UUID)` | NewKnowledge.Created | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### KnowledgeFollowUpService / KnowledgeFollowUpServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/knowledge/service/KnowledgeFollowUpService.java`](../../core/src/main/java/com/ekl/core/knowledge/service/KnowledgeFollowUpService.java)
- 주입받는 것: `KnowledgeFollowUpBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `detect()` | int | Finds new knowledge candidates. | 있음 | - |
| `candidates(RequestActor)` | List<KnowledgeFollowUp.Candidate> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `promote(RequestActor, UUID, KnowledgeFollowUp.Promote)` | KnowledgeFollowUp.Promoted | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `dismiss(RequestActor, UUID, KnowledgeFollowUp.Dismiss)` | CommandResult | - | 있음 | Conflict 409, Forbidden 403, NotFound 404 |
| `reviewDue(RequestActor)` | List<KnowledgeFollowUp.ReviewDue> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `completeReview(RequestActor, UUID, UUID, KnowledgeFollowUp.ReviewComplete)` | CommandResult | - | 있음 | Forbidden 403, NotFound 404, Unprocessable 422 |

### KnowledgeReviewService / KnowledgeReviewServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/knowledge/service/KnowledgeReviewService.java`](../../core/src/main/java/com/ekl/core/knowledge/service/KnowledgeReviewService.java)
- 주입받는 것: `CurrentSession`, `CommandBlo`, `KnowledgeReviewBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `submit(RequestActor, UUID, UUID, KnowledgeReview.Submit)` | UUID | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `linePreview(RequestActor, UUID, UUID)` | KnowledgeReview.LinePreview | - | 있음 | Forbidden 403, NotFound 404 |
| `withdraw(RequestActor, UUID, UUID, KnowledgeReview.Submit)` | long | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |
| `decide(RequestActor, UUID, String, KnowledgeReview.Decision)` | CommandResult | - | 있음 | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### KnowledgeWorkspaceService / KnowledgeWorkspaceServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/knowledge/service/KnowledgeWorkspaceService.java`](../../core/src/main/java/com/ekl/core/knowledge/service/KnowledgeWorkspaceService.java)
- 주입받는 것: `CurrentSession`, `KnowledgeWorkspaceBlo`, `CommandBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `drafts(RequestActor, String, int)` | CursorPage<KnowledgeWorkspace.Row> | - | 있음 | Unavailable 503 |
| `reviews(RequestActor, String, int)` | CursorPage<KnowledgeWorkspace.Row> | - | 있음 | Unavailable 503 |
| `detail(RequestActor, UUID)` | KnowledgeWorkspace.Detail | - | 있음 (noRollbackFor = BusinessException) | NotFound 404, Unavailable 503 |

## BLO

### IssueKnowledgeBlo / IssueKnowledgeBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/IssueKnowledgeBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/IssueKnowledgeBlo.java)
- 주입받는 것: `AuthorizationBlo`, `PolicyRegistrationBlo`, `CommandBlo`, `IssueKnowledgeDao`, `KnowledgeDraftDao`, `KnowledgeDao`, `IssueDao`, `IssueIntakeJobDao`, `OutboxDao`, `PolicyGraphDao`, `PolicyGraphBlo`, `ObjectProvider<KnowledgeDraftPort>`, `ClusterPermits`, `ClusterSettings`, `JsonMapper`, `String`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `create(SessionContext, UUID, String, IssueKnowledge)` | NewKnowledge.Created | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `nextRequested()` | Optional<RequestedDraft> | Takes the next requested draft with a lease (its own short transaction). | - |
| `prepareRequested(RequestedDraft)` | DraftWork | Checks the issue and either finishes the job here (the draft exists, or no AI prompt is set and the template draft is made) and returns null, or returns what the model needs. | Conflict 409, Unavailable 503, Unprocessable 422 |
| `generate(DraftWork)` | DraftOutcome | Asks the model for the draft. | Conflict 409, Unprocessable 422 |
| `completeRequested(DraftWork, DraftOutcome)` | void | Stores the AI original and the draft made from it, retries later, or falls back to the template draft. | Conflict 409, Unavailable 503, Unprocessable 422 |
| `failRequested(UUID, String)` | void | - | - |
| `DraftWork(RequestedDraft, UUID, UUID, long, String, KnowledgeDraftPort.Material)` | record | [S073] What the model gets: only the closed issue's own record, read while the issue was locked. | - |
| `DraftOutcome(KnowledgeDraftPort.Draft, String, boolean)` | record | - | - |

### KnowledgeBlo / KnowledgeBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeBlo.java)
- 주입받는 것: `KnowledgeDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findReadable(UUID, ReadScope)` | Optional<KnowledgeVersionSummary> | The row id under a permission decision made for that same resource (empty for another resource). | - |

### KnowledgeCommandBlo / KnowledgeCommandBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeCommandBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeCommandBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `DistributionCommandBlo`, `AuditBlo`, `KnowledgeDao`, `KnowledgeDraftDao`, `PolicyGraphBlo`, `PolicyGraphDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `editDraft(SessionContext, UUID, UUID, KnowledgeDraftEdit)` | CommandResult | - | Conflict 409, NotFound 404 |
| `addSource(SessionContext, UUID, UUID, KnowledgeSourceChange)` | CommandResult | - | Conflict 409, NotFound 404, Unprocessable 422 |
| `removeSource(SessionContext, UUID, UUID, UUID, Long)` | CommandResult | - | Conflict 409, NotFound 404, Unprocessable 422 |
| `retire(SessionContext, UUID, UUID, KnowledgeRetirement)` | CommandResult | - | Conflict 409, NotFound 404, Unavailable 503 |

### KnowledgeDraftBlo / KnowledgeDraftBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeDraftBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeDraftBlo.java)
- 주입받는 것: `AuthorizationBlo`, `PolicyRegistrationBlo`, `CommandBlo`, `KnowledgeDraftDao`, `KnowledgeDao`, `PolicyGraphDao`, `KnowledgeRevisionBlo`, `PolicyGraphBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `create(SessionContext, String, NewKnowledge)` | NewKnowledge.Created | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `revise(SessionContext, UUID, UUID)` | NewKnowledge.Created | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### KnowledgeFollowUpBlo / KnowledgeFollowUpBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeFollowUpBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeFollowUpBlo.java)
- 역할: Design 3.6 and 4.4.1: knowledge candidates are found by a periodic job (never on screen open), shown only to people who can read every Case in the group, and never draft or publish anything by themselves.
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `KnowledgeFollowUpDao`, `KnowledgeDao`, `AuditDao`, `int`, `int`, `int`, `int`, `KnowledgeRevisionBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `detect()` | int | - | - |
| `candidates(SessionContext)` | List<KnowledgeFollowUp.Candidate> | - | - |
| `promote(SessionContext, UUID, KnowledgeFollowUp.Promote)` | KnowledgeFollowUp.Promoted | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `dismiss(SessionContext, UUID, KnowledgeFollowUp.Dismiss)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404 |
| `reviewDue(SessionContext)` | List<KnowledgeFollowUp.ReviewDue> | - | - |
| `completeReview(SessionContext, UUID, UUID, KnowledgeFollowUp.ReviewComplete)` | CommandResult | - | Forbidden 403, NotFound 404, Unprocessable 422 |

### KnowledgeReviewBlo / KnowledgeReviewBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeReviewBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeReviewBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `DistributionCommandBlo`, `KnowledgeReviewDao`, `KnowledgeDao`, `IssueDao`, `AuditDao`, `KnowledgeWorkspaceDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `submit(SessionContext, UUID, UUID, KnowledgeReview.Submit)` | UUID | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `linePreview(SessionContext, UUID, UUID)` | KnowledgeReview.LinePreview | - | Forbidden 403, NotFound 404 |
| `withdraw(SessionContext, UUID, UUID, KnowledgeReview.Submit)` | long | The drafter withdraws a submission that has no final decision yet (design S04 [회수]). | Conflict 409, Forbidden 403, NotFound 404 |
| `decide(SessionContext, UUID, String, KnowledgeReview.Decision)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `step(SessionContext, UUID)` | KnowledgeReview.Step | - | - |

### KnowledgeRevisionBlo / KnowledgeRevisionBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeRevisionBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeRevisionBlo.java)
- 역할: Design 6.3.1: published knowledge is never edited in place.
- 주입받는 것: `AuthorizationBlo`, `PolicyRegistrationBlo`, `KnowledgeRevisionDao`, `KnowledgeDao`, `PolicyGraphDao`, `AuditDao`, `PolicyGraphBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `revise(SessionContext, UUID, UUID)` | NewKnowledge.Created | Opens a revision draft of the active published version. | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `mayRevise(SessionContext, UUID, UUID)` | boolean | True when the reader may open a revision of the version (WRITE on it and CREATE in its department). | - |

### KnowledgeWorkspaceBlo / KnowledgeWorkspaceBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeWorkspaceBlo.java`](../../core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeWorkspaceBlo.java)
- 주입받는 것: `KnowledgeWorkspaceDao`, `AuthorizationBlo`, `AuditBlo`, `KnowledgeReviewBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `drafts(SessionContext, String, int)` | CursorPage<KnowledgeWorkspace.Row> | - | - |
| `reviews(SessionContext, String, int)` | CursorPage<KnowledgeWorkspace.Row> | - | - |
| `detail(SessionContext, UUID)` | KnowledgeWorkspace.Detail | - | NotFound 404 |

## DAO

### IssueKnowledgeDao / IssueKnowledgeDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/IssueKnowledgeDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/IssueKnowledgeDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `draft(UUID)` | Optional<NewKnowledge.Created> | - | - |
| `material(UUID, UUID)` | IssueKnowledgeMaterial | The cleaned VOC and the current decision of the issue, the material of the AI draft with the outcome. | - |
| `organization(UUID)` | Optional<UUID> | - | - |
| `handlerSession(UUID, UUID, UUID)` | Optional<SessionContext> | - | - |

### KnowledgeDao / KnowledgeDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeDao.java)
- 역할: The owner of knowledge versions and of the knowledge, sources, edit history, draft origins and reuse records.
- 주입받는 것: `JdbcClient`
- 소유 표: knowledge.knowledge_versions
- Base: BaseDao
- [고유 SQL]: 9곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lock(UUID, UUID, UUID)` | Optional<LockedVersion> | - | - |
| `retire(UUID, UUID, long, String)` | void | - | - |
| `editDraft(UUID, long, UUID, String, byte[])` | void | - | - |
| `classification(UUID)` | int | Policy classification of the version (a source above it would leak through the knowledge). | - |
| `hasDocumentSource(UUID, UUID)` | boolean | - | - |
| `addRelatedSource(UUID, UUID, UUID, String)` | void | - | - |
| `removeRelatedSource(UUID, UUID)` | Optional<UUID> | Removes a RELATED document source and gives its document; empty when it is not one. | - |
| `touch(UUID, long)` | void | - | - |
| `createDraft(SessionContext, UUID, UUID, NewKnowledge, byte[])` | void | - | - |
| `addSource(UUID, NewKnowledge.Source, SourcePolicy)` | void | - | - |
| `lockActivePublished(UUID, UUID, UUID)` | Optional<KnowledgeRevisionPublished> | The active published version of the knowledge, locked, with its policy department and classification. | - |
| `insertRevision(UUID, UUID, UUID, UUID)` | void | Inserts version max+1 copying kind, body and sources of the published version. | - |
| `recordReuse(UUID, UUID, UUID, String, UUID)` | void | The knowledge version was applied when an issue closed (reuse record). | - |
| `registerDraftOrigin(UUID, UUID)` | void | - | - |
| `registerDraftOrigin(UUID, UUID, String, UUID)` | void | The draft's origin: AI (from the model's original) or TEMPLATE, with the AI result it came from if any. | - |
| `setReviewDue(UUID, long, OffsetDateTime)` | void | The next periodic review date of a published version (locked by the caller at expected). | - |
| `markInReview(UUID, UUID)` | void | The version is under review for its latest submission. | - |
| `publish(UUID)` | void | The version is published; its first periodic review is in 180 days (or when it expires, if sooner). | - |
| `returnToDraft(UUID)` | void | The version is a draft again (returned, rejected or withdrawn). | - |
| `activateIndex(UUID, UUID)` | void | This version and its index revision are searched, unless it is not in effect or a later one already is. | - |
| `deactivateIndex(UUID)` | void | Knowledge whose searched version is this one has no searched version any more. | - |
| `adoptPipelineIndex(UUID, UUID)` | void | Index revisions this pipeline already built for the current content (and policy) become the searched ones. | - |

### KnowledgeDraftDao / KnowledgeDraftDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeDraftDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeDraftDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lockSource(UUID, NewKnowledge.Source)` | Optional<SourcePolicy> | - | - |
| `matchesRequestedPolicy(UUID, UUID, String)` | boolean | - | - |
| `initialVersion(UUID)` | UUID | - | - |

### KnowledgeFollowUpDao / KnowledgeFollowUpDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeFollowUpDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeFollowUpDao.java)
- 역할: The owner of knowledge candidates and the issues behind them; the review date is written by KnowledgeDao.
- 주입받는 것: `JdbcClient`
- 소유 표: casework.knowledge_candidates
- Base: BaseDao
- [고유 SQL]: 2곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `repeatedWithoutEvidence(int, int)` | List<List<UUID>> | Groups of recently closed Cases that repeat the same type and product without a knowledge reference. | - |
| `collaborationWithoutKnowledge(int)` | List<UUID> | Recently closed Cases with related-department tasks whose AI knowledge setting stayed off. | - |
| `createCandidate(String, List<UUID>)` | void | - | - |
| `improvementTargets(int, int)` | List<UUID> | Active published versions with "needs improvement" feedback from at least threshold people in the window. | - |
| `createImprovementCandidate(UUID)` | void | - | - |
| `candidateKnowledge(UUID)` | Optional<KnowledgeFollowUp.KnowledgeRef> | - | - |
| `promoteRevision(UUID, long, UUID)` | void | - | - |
| `assignmentDepartment(UUID, UUID)` | Optional<UUID> | - | - |
| `openCandidates(UUID, UUID)` | List<KnowledgeFollowUpRow> | - | - |
| `candidateIssues(UUID)` | List<KnowledgeFollowUp.IssueRef> | - | - |
| `lockCandidate(UUID, UUID)` | Optional<KnowledgeFollowUpRow> | - | - |
| `promote(UUID, long, UUID)` | void | - | - |
| `dismiss(UUID, long, String)` | void | - | - |
| `reviewDue(UUID, UUID)` | List<KnowledgeFollowUp.ReviewDue> | - | - |
| `lockReviewDue(UUID, UUID, UUID)` | Optional<KnowledgeFollowUp.ReviewDue> | - | - |

### KnowledgeReviewDao / KnowledgeReviewDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeReviewDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeReviewDao.java)
- 역할: The owner of submissions, reviews and approval lines with their steps and decisions.
- 주입받는 것: `JdbcClient`
- 소유 표: knowledge.approval_lines
- Base: BaseDao
- [고유 SQL]: 7곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lockVersion(UUID, UUID, UUID)` | Optional<Version> | - | - |
| `step(UUID, UUID)` | Optional<Pending> | - | - |
| `stepForVersion(UUID, UUID, UUID)` | Optional<Pending> | - | - |
| `decidedByPerson(UUID, UUID)` | boolean | - | - |
| `caseSourceHash(UUID)` | byte[] | - | - |
| `agree(Pending, UUID, String)` | void | - | - |
| `earlierStepsDone(UUID)` | boolean | - | - |
| `samePerson(UUID, UUID)` | boolean | - | - |
| `documentSourceHash(UUID)` | byte[] | - | - |
| `submit(UUID, Version, UUID, byte[], byte[], List<KnowledgeReview.Adjustment>, List<KnowledgeReview.Adjustment>)` | UUID | - | Unprocessable 422 |
| `automaticAgreements(UUID)` | List<KnowledgeReview.LineDepartment> | Departments that would get an automatic agreement step (completed collaboration of the origin issue). | - |
| `activeDepartments(UUID)` | List<KnowledgeReview.LineDepartment> | - | - |
| `matchesSubmission(Version, byte[], byte[])` | boolean | - | - |
| `recordDecision(Version, Pending, UUID, String, String)` | void | - | - |
| `issueKnowledgeOff(UUID)` | boolean | True when the version was drafted from an issue whose knowledge setting is off (rejected, not turned on again). | - |
| `agreementDepartments(UUID)` | List<UUID> | - | - |
| `hasPlaceholder(UUID, String)` | boolean | - | - |
| `plannedTargetsHash(UUID)` | byte[] | - | - |
| `openLine(UUID)` | Optional<UUID> | - | - |
| `withdraw(Version, UUID, UUID, String)` | void | - | - |
| `approvers(UUID, UUID, UUID)` | List<SessionContext> | - | - |

### KnowledgeRevisionDao / KnowledgeRevisionDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeRevisionDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeRevisionDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `openVersion(UUID)` | Optional<UUID> | The open (DRAFT or REVIEW) version of the knowledge, if one exists. | - |

### KnowledgeWorkspaceDao / KnowledgeWorkspaceDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeWorkspaceDao.java`](../../core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeWorkspaceDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `candidates(UUID, UUID, UUID, int)` | List<UUID> | - | - |
| `reviewCandidates(UUID, UUID, UUID, int)` | List<UUID> | - | - |
| `row(ResourceReadScope)` | Optional<KnowledgeWorkspace.Row> | - | - |
| `detail(ResourceReadScope)` | Optional<StoredDetail> | - | - |
| `aiDraft(UUID)` | Optional<KnowledgeWorkspace.AiDraft> | [S073] The AI original (or failure) an issue draft began from; empty for a draft a person started. | - |
| `liveSources(UUID)` | List<KnowledgeWorkspace.Source> | - | - |
| `sourceCount(UUID)` | int | - | - |

## 작업자

### IssueKnowledgeDraftScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/knowledge/IssueKnowledgeDraftScheduler.java`](../../core/src/main/java/com/ekl/core/knowledge/IssueKnowledgeDraftScheduler.java)
- 역할: Creates the knowledge drafts requested by the AI knowledge setting of closed Cases.
- 주입받는 것: `IssueKnowledgeService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `draft()` | void | - | - |

### KnowledgeCandidateScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/knowledge/KnowledgeCandidateScheduler.java`](../../core/src/main/java/com/ekl/core/knowledge/KnowledgeCandidateScheduler.java)
- 역할: Periodic knowledge candidate detection (design 4.4.1: found by a job, never computed on screen open).
- 주입받는 것: `KnowledgeFollowUpService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `name()` | String | - | - |
| `run()` | int | - | - |
| `detect()` | void | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| ApprovalLine | record | One approval line of a knowledge version: its number, drafter and where it stands. |
| IssueKnowledge | record |  |
| IssueKnowledgeMaterial | record |  |
| KnowledgeCandidate | record | A signal that some closed issues or a published version should become (better) knowledge. |
| KnowledgeDraftEdit | record |  |
| KnowledgeFollowUpRow | record |  |
| KnowledgeRetirement | record |  |
| KnowledgeRevisionPublished | record |  |
| KnowledgeSourceChange | record | Adds a published document version as a RELATED official source of a draft (design 6.3.1 공식 근거 선택). |
| KnowledgeVersionSummary | record |  |
| LockedVersion | record |  |
| NewKnowledge | record |  |
| SourcePolicy | record |  |
| StoredDetail | record |  |
