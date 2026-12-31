# core-retrieval 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["DocumentQueryController"]
    n1["EvaluationController"]
    n2["PipelineManagementController"]
    n3["RagTraceController"]
  end
  subgraph Service["Service"]
    n4["DocumentQueryService"]
    n5["EvaluationService"]
    n6["PipelineManagementService"]
    n7["RagTraceService"]
  end
  subgraph BLO["BLO"]
    n8["DocumentQueryBlo"]
    n9["EvaluationBlo"]
    n10["EvaluationClassify"]
    n11["EvaluationTracking"]
    n12["PipelineManagementBlo"]
    n13["QueryCandidates"]
    n14["QueryChecks"]
    n15["QueryFinish"]
    n16["QueryModelCalls"]
    n17["QuerySelection"]
    n18["RagTraceBlo"]
    n19["RetrievalBlo"]
  end
  subgraph DAO["DAO"]
    n20["DocumentQueryDao"]
    n21["EvalRunDao"]
    n22["EvalSetDao"]
    n23["EvaluationQueryDao"]
    n24["PipelineManagementDao"]
    n25["RagTraceDao"]
    n26["RetrievalDao"]
  end
  subgraph worker["작업자"]
    n27["TextEmbedding"]
    n28["TrackingConfiguration"]
  end
  subgraph other["다른 영역"]
    n29["AuditDao"]
    n30["AuthorizationBlo"]
    n31["CommandBlo"]
    n32["DirectoryDao"]
    n33["DocumentDao"]
    n34["KnowledgeDao"]
    n35["OutboxDao"]
  end
  n8 --> n30
  n8 --> n20
  n8 --> n13
  n8 --> n15
  n8 --> n16
  n8 --> n17
  n0 --> n4
  n4 --> n31
  n4 --> n8
  n9 --> n30
  n9 --> n8
  n9 --> n20
  n9 --> n21
  n9 --> n22
  n9 --> n10
  n9 --> n23
  n9 --> n11
  n10 --> n21
  n10 --> n22
  n10 --> n23
  n10 --> n11
  n1 --> n5
  n5 --> n9
  n12 --> n29
  n12 --> n30
  n12 --> n31
  n12 --> n32
  n12 --> n33
  n12 --> n23
  n12 --> n34
  n12 --> n35
  n12 --> n24
  n2 --> n6
  n6 --> n12
  n13 --> n30
  n13 --> n31
  n13 --> n20
  n13 --> n14
  n14 --> n30
  n14 --> n20
  n15 --> n30
  n15 --> n31
  n15 --> n20
  n15 --> n14
  n15 --> n17
  n16 --> n27
  n17 --> n31
  n17 --> n20
  n17 --> n14
  n18 --> n29
  n18 --> n30
  n18 --> n25
  n3 --> n7
  n7 --> n18
  n19 --> n26
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 4 |
| Service | 4 |
| BLO | 12 |
| DAO | 7 |
| 작업자 | 2 |

## Controller

### DocumentQueryController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/retrieval/controller/DocumentQueryController.java`](../../core/src/main/java/com/ekl/core/retrieval/controller/DocumentQueryController.java)
- 주입받는 것: `DocumentQueryService`
- 기본 경로: `/api/v1/rag/queries`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/rag/queries` | query | DocumentQueryRequest | DocumentQueryResponse | - |

### EvaluationController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/retrieval/controller/EvaluationController.java`](../../core/src/main/java/com/ekl/core/retrieval/controller/EvaluationController.java)
- 주입받는 것: `EvaluationService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/eval-sets` | loadSet | EvaluationSetInputRequest | Map<String, UUID> | - |
| POST `/api/v1/feedback/{id}/eval-items` | promote | EvaluationPromoteInputRequest | EvaluationPromotedResponse | - |
| POST `/api/v1/pipelines/{id}/eval-runs` | run | EvaluationRunInputRequest | EvaluationRunResultResponse | - |

### PipelineManagementController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/retrieval/controller/PipelineManagementController.java`](../../core/src/main/java/com/ekl/core/retrieval/controller/PipelineManagementController.java)
- 주입받는 것: `PipelineManagementService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/pipelines` | overview | - | PipelineManagementOverviewResponse | - |
| POST `/api/v1/pipelines/{id}/{command:activate|rollback}` | change | PipelineManagementSwitchRequest | Map<String, UUID> | - |
| POST `/api/v1/triage-prompts/{prompt}/{command:activate|rollback}` | changeTriage | PipelineManagementTriageSwitchRequest | Map<String, UUID> | - |
| POST `/api/v1/triage-rules/activate` | useTriageRules | PipelineManagementRulesSwitchRequest | Map<String, UUID> | - |
| PUT `/api/v1/triage-departments/{id}/duty` | setDuty | PipelineManagementDutyChangeRequest | Map<String, UUID> | - |
| POST `/api/v1/pipelines/{id}/candidate-index` | prepare | - | Map<String, UUID> | - |

### RagTraceController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/retrieval/controller/RagTraceController.java`](../../core/src/main/java/com/ekl/core/retrieval/controller/RagTraceController.java)
- 주입받는 것: `RagTraceService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/rag-requests` | recent | - | List<RagTraceSummaryResponse> | - |
| GET `/api/v1/rag-requests/{id}` | detail | - | RagTraceDetailResponse | - |

## Service

### DocumentQueryService / DocumentQueryServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/retrieval/service/DocumentQueryService.java`](../../core/src/main/java/com/ekl/core/retrieval/service/DocumentQueryService.java)
- 주입받는 것: `DocumentQueryBlo`, `CurrentSession`, `CommandBlo`, `PlatformTransactionManager`, `RateLimiter`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `query(RequestActor, Request)` | Response | Four short transactions with every model call between them. | 없음 | BadRequest 400, NotFound 404, Unavailable 503 |

### EvaluationService / EvaluationServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/retrieval/service/EvaluationService.java`](../../core/src/main/java/com/ekl/core/retrieval/service/EvaluationService.java)
- 주입받는 것: `EvaluationBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `loadSet(RequestActor, Evaluation.SetInput)` | UUID | - | 있음 | Conflict 409, Forbidden 403 |
| `run(RequestActor, UUID, Evaluation.RunInput)` | Evaluation.RunResult | - | 없음 | Forbidden 403, NotFound 404, Unavailable 503 |
| `promote(RequestActor, UUID, Evaluation.PromoteInput)` | Evaluation.Promoted | Not one transaction on purpose: a run calls the embedding and rerank models for every question, and no connection or lock should be held meanwhile. | 있음 | Conflict 409, Forbidden 403, NotFound 404 |

### PipelineManagementService / PipelineManagementServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/retrieval/service/PipelineManagementService.java`](../../core/src/main/java/com/ekl/core/retrieval/service/PipelineManagementService.java)
- 주입받는 것: `PipelineManagementBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `overview(RequestActor)` | PipelineManagement.Overview | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Forbidden 403 |
| `change(RequestActor, UUID, String, boolean, PipelineManagement.Switch)` | CommandResult | - | 있음 | Conflict 409, Forbidden 403, Unavailable 503 |
| `prepare(RequestActor, UUID, String)` | CommandResult | - | 있음 | Conflict 409, Forbidden 403, Unavailable 503 |
| `changeTriage(RequestActor, String, String, boolean, PipelineManagement.TriageSwitch)` | CommandResult | - | 있음 | BadRequest 400, Conflict 409, Forbidden 403, Unavailable 503 |
| `useTriageRules(RequestActor, String, PipelineManagement.RulesSwitch)` | CommandResult | - | 있음 | BadRequest 400, Conflict 409, Forbidden 403, Unavailable 503 |
| `setDuty(RequestActor, UUID, String, PipelineManagement.DutyChange)` | CommandResult | - | 있음 | BadRequest 400, Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### RagTraceService / RagTraceServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/retrieval/service/RagTraceService.java`](../../core/src/main/java/com/ekl/core/retrieval/service/RagTraceService.java)
- 주입받는 것: `RagTraceBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `recent(RequestActor, String, Integer)` | List<RagTrace.Summary> | - | 있음 (readOnly = true) | BadRequest 400, Forbidden 403 |
| `detail(RequestActor, UUID)` | RagTrace.Detail | Writes an audit event for every view, so it is not read-only. | 있음 | Forbidden 403, NotFound 404 |

## BLO

### DocumentQueryBlo / DocumentQueryBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/DocumentQueryBlo.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/DocumentQueryBlo.java)
- 역할: One question runs as short locked transactions with every model call between them (S069): start (tx) → understand (embedding, morphemes) → retrieve (tx) → rerank → select (tx) → generate → finish (tx).
- 주입받는 것: `AuthorizationBlo`, `DocumentQueryDao`, `QueryCandidates`, `QuerySelection`, `QueryFinish`, `QueryModelCalls`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `open(Request)` | DocumentQueryFlow | Checks the question (400) before the session or any lock. | BadRequest 400 |
| `start(DocumentQueryFlow, SessionContext)` | void | The linked issue and the active pipeline (tx). | NotFound 404 |
| `understand(DocumentQueryFlow)` | void | Question vector and keywords from the embedding and morpheme models (no tx, lock or connection). | - |
| `retrieve(DocumentQueryFlow, SessionCheck)` | void | Permission filter, search and graph candidates, then the per-hit check before any text goes to the reranker (tx). | Unavailable 503 |
| `rerank(DocumentQueryFlow)` | void | Orders the candidates with the rerank model (no tx, lock or connection). | - |
| `select(DocumentQueryFlow, boolean, SessionCheck)` | DocumentQuery.Prepared | Picks the context and checks permissions again (tx). | Unavailable 503 |
| `generate(DocumentQuery.Prepared)` | DocumentQuery.Generation | Generation phase: calls the model with no transaction, lock or connection held. | - |
| `finish(DocumentQuery.Prepared, DocumentQuery.Generation, SessionCheck)` | Response | Finishing phase, in a new locked transaction: permissions checked again, output checked, request recorded. | Unavailable 503 |
| `probeGeneration(Pipeline, String, List<Hit>)` | DocumentQuery.Probe | Prompt injection evaluation: generates a real answer from the given hits and applies the same output checks a user's answer passes (links, citations, no evidence). | - |
| `found(DocumentQueryFlow, SessionCheck)` | List<DocumentQuery.Found> | [S076] The VOC assistant's search tool, after retrieve and rerank (tx): the chosen hits once permissions are checked again, with no generation and no request record. | Unavailable 503 |
| `related(SessionContext, UUID, String, int, SessionCheck)` | List<DocumentQuery.Found> | [S083] The VOC assistant's follow_relation tool (tx): resources the knowledge graph links to one the runner can read, under the same search filter, each with the walk that reached it. | Unavailable 503 |
| `rankForEvaluation(SessionContext, Pipeline, String, int)` | DocumentQuery.Ranked | Retrieval and ordering only, for the release gate (no lock, no generation, no request record). | - |

### EvaluationBlo / EvaluationBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/EvaluationBlo.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/EvaluationBlo.java)
- 역할: Release gate (design 9).
- 주입받는 것: `AuthorizationBlo`, `EvaluationQueryDao`, `DocumentQueryDao`, `DocumentQueryBlo`, `JsonMapper`, `EvaluationClassify`, `EvaluationTracking`, `EvalSetDao`, `EvalRunDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `loadSet(SessionContext, Evaluation.SetInput)` | UUID | - | Conflict 409, Forbidden 403 |
| `run(SessionContext, UUID, Evaluation.RunInput)` | Evaluation.RunResult | - | Forbidden 403, NotFound 404, Unavailable 503 |
| `promote(SessionContext, UUID, Evaluation.PromoteInput)` | Evaluation.Promoted | Turns one answer feedback into an evaluation question (R52). | Conflict 409, Forbidden 403, NotFound 404 |

### EvaluationClassify / EvaluationClassifyImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/EvaluationClassify.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/EvaluationClassify.java)
- 역할: A CLASSIFY set: loading it and running a triage prompt over it against the keyword rule.
- 주입받는 것: `EvaluationQueryDao`, `JsonMapper`, `ObjectProvider<TriagePort>`, `EvaluationTracking`, `EvalSetDao`, `EvalRunDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `loadClassifySet(SessionContext, Evaluation.SetInput, byte[])` | UUID | A CLASSIFY set: each item is a cleaned VOC text with the type and main department a reviewer expects. | - |
| `runClassify(SessionContext, UUID, Evaluation.SetSummary, String)` | Evaluation.RunResult | Asks the triage prompt about every item with the organization's departments as candidates, the way the intake job does, and compares the answers with the expected type and department. | Unavailable 503 |

### EvaluationTracking / EvaluationTrackingImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/EvaluationTracking.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/EvaluationTracking.java)
- 역할: Sends an evaluation's numbers to the experiment tracker after the run is committed.
- 주입받는 것: `ExperimentTracker`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `track(UUID, Evaluation.SetSummary, UUID, Map<String, Object>, String, Map<String, Object>)` | void | Numbers and configuration names only, after the run is committed: the database row is the verdict of record and a tracker failure only logs. | - |

### PipelineManagementBlo / PipelineManagementBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/PipelineManagementBlo.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/PipelineManagementBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `PipelineManagementDao`, `EvaluationQueryDao`, `OutboxDao`, `DocumentDao`, `KnowledgeDao`, `DirectoryDao`, `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `overview(SessionContext)` | PipelineManagement.Overview | - | Forbidden 403 |
| `change(SessionContext, UUID, String, boolean, PipelineManagement.Switch)` | CommandResult | - | Conflict 409, Forbidden 403, Unavailable 503 |
| `prepare(SessionContext, UUID, String)` | CommandResult | Builds an index with a pipeline version next to the active one, so it can be evaluated before a switch. | Conflict 409, Forbidden 403, Unavailable 503 |
| `changeTriage(SessionContext, String, String, boolean, PipelineManagement.TriageSwitch)` | CommandResult | Activates a triage prompt with a HOLDOUT CLASSIFY PASS run of it, or rolls back to one activated before. | BadRequest 400, Conflict 409, Forbidden 403, Unavailable 503 |
| `useTriageRules(SessionContext, String, PipelineManagement.RulesSwitch)` | CommandResult | Turns the active triage prompt off: intake uses the keyword rule only. | BadRequest 400, Conflict 409, Forbidden 403, Unavailable 503 |
| `setDuty(SessionContext, UUID, String, PipelineManagement.DutyChange)` | CommandResult | Sets what a department does for the triage prompt (an empty duty clears it). | BadRequest 400, Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |

### QueryCandidates / QueryCandidatesImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/QueryCandidates.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/QueryCandidates.java)
- 역할: Phase 1 and 2 of a question: start (tx) and the permission-filtered search with graph candidates (tx).
- 주입받는 것: `AuthorizationBlo`, `DocumentQueryDao`, `CommandBlo`, `QueryChecks`, `int`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `open(Request)` | DocumentQueryFlow | The question and its size, checked before anything else (400). | BadRequest 400 |
| `start(DocumentQueryFlow, SessionContext)` | void | The linked issue must be readable; reads the active pipeline. | NotFound 404 |
| `retrieve(DocumentQueryFlow, SessionCheck)` | void | - | Unavailable 503 |
| `withGraph(boolean, SearchFilter, Pipeline, String, List<Hit>)` | List<Hit> | GraphRAG: adds resources linked to the search hits through the knowledge graph, after the search and before rerank, so the reranker decides whether they belong in the context. | - |

### QueryChecks / QueryChecksImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/QueryChecks.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/QueryChecks.java)
- 역할: The permission re-checks between a question's phases.
- 주입받는 것: `AuthorizationBlo`, `DocumentQueryDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `stillAllowed(SessionCheck, SessionContext, List<Hit>)` | boolean | The asker's session is unchanged and every hit is still searchable under the same policy, read again now. | - |
| `readable(SessionContext, String, UUID)` | boolean | - | - |

### QueryFinish / QueryFinishImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/QueryFinish.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/QueryFinish.java)
- 역할: Phase 4 of a question and the assistant tools: permissions checked again, output checked, request recorded (tx).
- 주입받는 것: `AuthorizationBlo`, `DocumentQueryDao`, `CommandBlo`, `QueryChecks`, `QuerySelection`, `int`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `finish(Prepared, Generation, SessionCheck)` | Response | - | Unavailable 503 |
| `accept(Prepared, GenerationPort.GeneratedAnswer)` | Response | Output checks on a generated answer; the answer is only returned when every one passes. | - |
| `found(DocumentQueryFlow, SessionCheck)` | List<DocumentQuery.Found> | [S076] The VOC assistant's search tool: the chosen hits once permissions are checked again (tx). | Unavailable 503 |
| `related(SessionContext, UUID, String, int, SessionCheck)` | List<DocumentQuery.Found> | - | Unavailable 503 |

### QueryModelCalls / QueryModelCallsImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/QueryModelCalls.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/QueryModelCalls.java)
- 역할: Every model call of a question: embedding and morphemes, rerank, answer.
- 주입받는 것: `ObjectProvider<GenerationPort>`, `ObjectProvider<RetrievalModelPort>`, `TextEmbedding`, `boolean`, `boolean`, `String`, `ClusterPermits`, `ClusterSettings`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `vector(Pipeline, String)` | String | The question vector from the pipeline's embedding model (null: keyword-only search). | - |
| `understand(DocumentQueryFlow)` | void | The question vector comes from the same model the active pipeline indexed with; no vector means keyword-only search, shown to the user as degraded. | - |
| `rerank(DocumentQueryFlow)` | void | - | - |
| `generate(Prepared)` | Generation | Runs between the selecting and the finishing transactions. | - |
| `keywords(Pipeline, String)` | String | [S063] A pipeline that indexed chunks as Kiwi morphemes is searched with the question's morphemes. | - |
| `modelRerank(String, String, List<Hit>, int, Trace)` | List<Hit> | Orders candidates with the pipeline's rerank model. | - |

### QuerySelection / QuerySelectionImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/QuerySelection.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/QuerySelection.java)
- 역할: Phase 3 of a question: the context, chosen and checked again before any text goes to the model (tx).
- 주입받는 것: `DocumentQueryDao`, `CommandBlo`, `QueryChecks`, `int`, `boolean`, `boolean`, `int`, `boolean`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `select(DocumentQueryFlow, boolean, SessionCheck)` | Prepared | - | Unavailable 503 |
| `prepared(DocumentQueryFlow, Map<String, Hit>, boolean, Response)` | Prepared | - | - |
| `graphSlot(boolean, SearchFilter, Pipeline, String, List<Hit>, List<Hit>)` | List<Hit> | Multi-hop context: the reranker scores each chunk against the question alone, so a resource that is only linked to the best evidence (a runbook for the cause the top hit names) ranks low. | - |
| `withNeighbors(List<Hit>)` | List<Hit> | [S083] A chunk is often one sentence, so a runbook found by its last step ("충전 뒤 원래 업체로 되돌린다") reaches the model without its first step. | - |
| `procedureSlot(String, List<Hit>, List<Hit>)` | List<Hit> | [S083] Category as a priority, never a filter: when the question asks what to do and no document in the context is a procedure (confirmed category, else the AI suggestion of that version), the best procedure candidate already in retrieved takes the lowest place that is not the graph candidate. | - |

### RagTraceBlo / RagTraceBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/RagTraceBlo.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/RagTraceBlo.java)
- 역할: The trace follows the same rule as search: a chunk's title and text are shown only when the viewer can read its resource now.
- 주입받는 것: `AuthorizationBlo`, `RagTraceDao`, `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `recent(SessionContext, String, Integer)` | List<RagTrace.Summary> | - | BadRequest 400, Forbidden 403 |
| `detail(SessionContext, UUID)` | RagTrace.Detail | - | Forbidden 403, NotFound 404 |

### RetrievalBlo / RetrievalBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/blo/RetrievalBlo.java`](../../core/src/main/java/com/ekl/core/retrieval/blo/RetrievalBlo.java)
- 주입받는 것: `RetrievalDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `searchKeywords(ResourceSearchScope, String, int)` | List<KeywordHit> | - | - |

## DAO

### DocumentQueryDao / DocumentQueryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/DocumentQueryDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/DocumentQueryDao.java)
- 주입받는 것: `JdbcClient`, `JsonMapper`, `boolean`
- 소유 표: 없음(조회 전용)
- Base: 없음
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `pipeline(UUID)` | Optional<Pipeline> | - | - |
| `indexed(UUID, String)` | List<UUID> | - | - |
| `search(SearchFilter, String, Pipeline, String, int)` | List<Hit> | Hybrid search over the indexed resources the filter allows (one SQL statement). | - |
| `searchPipelineIndex(SearchFilter, String, Pipeline, String, int)` | List<Hit> | The same search over the index the given pipeline built, active or not (release gate evaluation). | - |
| `eligibleRevisions(SearchFilter, UUID)` | List<UUID> | [S083] The live index revisions of one resource that pass the search filter (empty when it cannot be read). | - |
| `neighbors(List<UUID>, int)` | List<DocumentNeighbor> | [S083] For each given chunk, the chunks of the same revision and ACL within chars characters of it, nearest first (the chunk itself at distance 0). | - |
| `documentCategories(List<UUID>)` | Map<UUID, String> | [S083] Category of each document version: the confirmed category of its document, else the AI suggestion. | - |
| `graphNeighbors(boolean, SearchFilter, Pipeline, List<UUID>, String, int, int)` | List<Hit> | - | - |
| `pipeline(UUID, UUID)` | Optional<Pipeline> | A pipeline version as the query path uses it, active or not. | - |
| `eligible(SearchFilter)` | List<UUID> | Indexed resources the filter allows, without ranking (equivalence checks and the ALL_FILTERED reason). | - |
| `permitted(SearchFilter, String)` | List<UUID> | Every resource of a type the filter allows, indexed or not (equivalence checks with per-resource evaluation). | - |
| `isCurrent(UUID, Hit)` | boolean | - | - |
| `record(SessionContext, Pipeline, UUID, byte[], int, Response, String, String, List<Hit>, Map<String, Hit>, Trace)` | void | - | - |

### EvalRunDao / EvalRunDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/EvalRunDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/EvalRunDao.java)
- 역할: The owner of evaluation runs: started PENDING, finished once with a verdict.
- 주입받는 것: `JdbcClient`
- 소유 표: eval.eval_runs
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `startRun(UUID, UUID, String, UUID, String)` | UUID | triagePrompt: the triage prompt a CLASSIFY run measures, null for other runs. | - |
| `finishRun(UUID, String, String, String, int, boolean)` | void | - | - |

### EvalSetDao / EvalSetDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/EvalSetDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/EvalSetDao.java)
- 역할: The owner of evaluation sets, their items and the approved feedback behind each item.
- 주입받는 것: `JdbcClient`
- 소유 표: eval.eval_sets
- Base: BaseDao
- [고유 SQL]: 3곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `setHash(UUID)` | Optional<byte[]> | - | - |
| `maxVersion(String, String)` | int | - | - |
| `lockDevSets()` | void | Serializes promotions: each one writes the next DEV version. | - |
| `insertSet(String, String, int, byte[])` | UUID | - | - |
| `insertItem(UUID, Evaluation.Item, String, UUID)` | UUID | - | - |
| `copyItem(UUID, UUID)` | void | Copies one item into another set with the feedback it was promoted from, keeping the original approver. | - |
| `insertItemSource(UUID, UUID, UUID)` | void | - | - |

### EvaluationQueryDao / EvaluationQueryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/EvaluationQueryDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/EvaluationQueryDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `user(UUID, String)` | Optional<UUID> | - | - |
| `sourcesByTitle(UUID, Collection<String>)` | Map<String, List<UUID>> | Published documents and active knowledge versions of the organization with exactly this title. | - |
| `set(String, String, int)` | Optional<Evaluation.SetSummary> | - | - |
| `groupsInOtherSplit(Collection<String>, String)` | List<String> | Group keys already used by a set of the other split (DEV and HOLDOUT must never share a group). | - |
| `feedbackCandidates(UUID)` | List<Evaluation.FeedbackCandidate> | Answer feedback of the organization, newest first, with whether it already became an evaluation item. | - |
| `answerFeedback(UUID, UUID)` | Optional<Map.Entry<UUID, Boolean>> | Author of answer feedback in the organization, and whether it was promoted already. | - |
| `sets(UUID)` | List<Evaluation.SetSummary> | - | - |
| `items(UUID, UUID)` | List<Evaluation.Item> | - | - |
| `subject(UUID, UUID)` | Optional<SessionContext> | The evaluation subject as a session: the user's first active assignment, like a login would pick it. | - |
| `coverage(UUID)` | List<Evaluation.Coverage> | - | - |
| `departmentsByName(UUID, Collection<String>)` | Map<String, List<UUID>> | Active departments of the organization by name; a name may match several. | - |
| `departments(UUID, int)` | List<IssueIntakeJobDepartment> | The candidate list triage sends to the model, in the same order as the intake job. | - |

### PipelineManagementDao / PipelineManagementDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/PipelineManagementDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/PipelineManagementDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: ops.active_pipeline
- Base: BaseDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `active(UUID)` | Optional<UUID> | - | - |
| `versions()` | List<PipelineManagement.Version> | - | - |
| `runs(UUID)` | List<PipelineManagement.Run> | - | - |
| `history(UUID)` | List<PipelineManagement.History> | - | - |
| `hasGate(UUID, UUID, UUID)` | boolean | - | - |
| `wasActivated(UUID, UUID)` | boolean | - | - |
| `switchTo(SessionContext, UUID, UUID, UUID, String)` | UUID | - | - |
| `activeTriagePrompt(UUID)` | Optional<String> | - | - |
| `triageHistory(UUID)` | List<PipelineManagement.TriageHistory> | - | - |
| `hasTriageGate(UUID, String, UUID)` | boolean | - | - |
| `wasTriageActivated(UUID, String)` | boolean | - | - |
| `switchTriage(SessionContext, String, String, UUID, String)` | UUID | - | - |
| `triageDepartments(UUID)` | List<PipelineManagement.TriageDepartment> | - | - |

### RagTraceDao / RagTraceDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/RagTraceDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/RagTraceDao.java)
- 주입받는 것: `JdbcClient`, `JsonMapper`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `recent(UUID, String, int)` | List<RagTrace.Summary> | - | - |
| `find(UUID, UUID)` | Optional<RagTrace.Detail> | - | - |
| `sources(UUID)` | List<RagTrace.StoredSource> | - | - |
| `paths(UUID)` | List<RagTrace.StoredPath> | - | - |

### RetrievalDao / RetrievalDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/retrieval/dao/RetrievalDao.java`](../../core/src/main/java/com/ekl/core/retrieval/dao/RetrievalDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `searchKeywords(ResourceSearchScope, String, int)` | List<KeywordHit> | - | - |

## 작업자

### TextEmbedding / ModelTextEmbedding

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/retrieval/TextEmbedding.java`](../../core/src/main/java/com/ekl/core/retrieval/TextEmbedding.java)
- 역할: Turns text into pgvector literals with the pipeline's embedding model, wherever that model runs.
- 주입받는 것: `ObjectProvider<RetrievalModelPort>`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `query(EmbeddingModel, String)` | String | The question vector, or null when the model cannot be reached (search then runs keyword only, degraded). | - |
| `documents(EmbeddingModel, List<String>)` | List<String> | Vectors for chunk texts in the same order. | - |

### TrackingConfiguration

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/retrieval/tracking/TrackingConfiguration.java`](../../core/src/main/java/com/ekl/core/retrieval/tracking/TrackingConfiguration.java)
- 역할: Off by default: evaluation runs are recorded only in the database.

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| ActivePipeline | record | The organization's active pipeline (one row per organization). |
| DocumentNeighbor | record | [S083] A chunk of the same index revision and ACL as a sent chunk, with its distance from it. |
| EmbeddingModel | record | The embedding model of a pipeline version. |
| EvalRun | record | One gate run of a pipeline version against an evaluation set. |
| EvalSet | record | One evaluation set: a task, a split (DEV or HOLDOUT) and its version. |
| ExperimentTracker | interface | Where finished evaluation runs are also recorded for trend comparison (MLflow). |
| KeywordHit | record |  |
