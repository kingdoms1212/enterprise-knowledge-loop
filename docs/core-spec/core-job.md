# core-job 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["JobOperationsController"]
  end
  subgraph flow["flow"]
    n1["GraphExtractionFlow"]
    n2["KeywordTokenFlow"]
    n3["VectorBackfillFlow"]
  end
  subgraph Service["Service"]
    n4["DocumentIndexService"]
    n5["DocumentParseJobService"]
    n6["GraphExtractionService"]
    n7["JobOperationsService"]
    n8["KeywordTokenService"]
    n9["VectorBackfillService"]
  end
  subgraph BLO["BLO"]
    n10["DocumentIndexBlo"]
    n11["DocumentIndexJobBlo"]
    n12["DocumentParseJobBlo"]
    n13["GraphExtractionBlo"]
    n14["JobOperationsBlo"]
    n15["KeywordTokenBlo"]
    n16["VectorBackfillBlo"]
  end
  subgraph DAO["DAO"]
    n17["DocumentIndexDao"]
    n18["DocumentParseJobDao"]
    n19["GraphExtractionDao"]
    n20["JobOperationsDao"]
  end
  subgraph worker["작업자"]
    n21["DocumentIndexScheduler"]
    n22["DocumentParseScheduler"]
    n23["DocumentParseWorker"]
    n24["GraphExtractionScheduler"]
    n25["KeywordTokenScheduler"]
    n26["VectorBackfillScheduler"]
  end
  subgraph other["다른 영역"]
    n27["AuditDao"]
    n28["AuthorizationBlo"]
    n29["CommandBlo"]
    n30["DocumentDao"]
    n31["IssueDao"]
    n32["KnowledgeDao"]
    n33["OutboxDao"]
  end
  n10 --> n30
  n10 --> n17
  n10 --> n32
  n11 --> n29
  n11 --> n10
  n11 --> n17
  n11 --> n32
  n11 --> n33
  n21 --> n4
  n4 --> n11
  n12 --> n30
  n12 --> n18
  n12 --> n33
  n5 --> n12
  n22 --> n23
  n23 --> n5
  n13 --> n19
  n1 --> n6
  n24 --> n1
  n6 --> n13
  n14 --> n27
  n14 --> n28
  n14 --> n29
  n14 --> n30
  n14 --> n31
  n14 --> n20
  n14 --> n33
  n0 --> n7
  n7 --> n14
  n15 --> n17
  n2 --> n8
  n25 --> n2
  n8 --> n15
  n16 --> n17
  n3 --> n9
  n26 --> n3
  n9 --> n16
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| flow | 3 |
| Service | 6 |
| BLO | 7 |
| DAO | 4 |
| 작업자 | 6 |

## Controller

### JobOperationsController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/job/controller/JobOperationsController.java`](../../core/src/main/java/com/ekl/core/job/controller/JobOperationsController.java)
- 주입받는 것: `JobOperationsService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/operations/capabilities` | capabilities | - | Map<String, Boolean> | - |
| GET `/api/v1/operations` | dashboard | - | JobOperationsDashboardResponse | - |
| GET `/api/v1/jobs/{id}` | job | - | JobOperationsJobResponse | - |
| POST `/api/v1/jobs/{id}/retry` | retry | JobOperationsRetryRequest | Map<String, UUID> | - |

## flow

### GraphExtractionFlow / GraphExtractionFlowImpl

- 계층: flow
- 원본: [`core/src/main/java/com/ekl/core/job/flow/GraphExtractionFlow.java`](../../core/src/main/java/com/ekl/core/job/flow/GraphExtractionFlow.java)
- 역할: The graph extraction of one revision: no transaction here; each database step is its own Service call.
- 주입받는 것: `GraphExtractionService`, `ObjectProvider<GraphExtractionPort>`, `ClusterMarks`, `ClusterPermits`, `ClusterSettings`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `runNext()` | boolean | Takes the next revision no server works on, extracts and stores its graph. | - |
| `extract(GraphExtractionJob)` | ExtractedGraph | The model step alone (no database): the extraction model reads the job's text. | - |

### KeywordTokenFlow / KeywordTokenFlowImpl

- 계층: flow
- 원본: [`core/src/main/java/com/ekl/core/job/flow/KeywordTokenFlow.java`](../../core/src/main/java/com/ekl/core/job/flow/KeywordTokenFlow.java)
- 역할: The keyword tokens of one revision: no transaction here; each database step is its own Service call.
- 주입받는 것: `KeywordTokenService`, `ObjectProvider<RetrievalModelPort>`, `ClusterMarks`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `runNext()` | boolean | Takes the next revision no server works on, tokenizes and stores it. | - |
| `tokenize(PendingTokens)` | Map<UUID, String> | The model step alone (no database): the morpheme analyzer, chunk by chunk in batches. | - |

### VectorBackfillFlow / VectorBackfillFlowImpl

- 계층: flow
- 원본: [`core/src/main/java/com/ekl/core/job/flow/VectorBackfillFlow.java`](../../core/src/main/java/com/ekl/core/job/flow/VectorBackfillFlow.java)
- 역할: The vectors of one revision: no transaction here; each database step is its own Service call.
- 주입받는 것: `VectorBackfillService`, `TextEmbedding`, `ClusterMarks`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `runNext()` | boolean | Takes the next revision no server works on, embeds and stores it. | - |
| `embed(PendingVectors)` | Map<UUID, String> | The model step alone (no database): the pipeline's embedding model. | - |

## Service

### DocumentIndexService / DocumentIndexServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/job/service/DocumentIndexService.java`](../../core/src/main/java/com/ekl/core/job/service/DocumentIndexService.java)
- 주입받는 것: `DocumentIndexJobBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `claim(String)` | Optional<DocumentOutboxJob> | - | 규칙 (쓰기) | - |
| `claimKnowledge(String)` | Optional<DocumentOutboxJob> | - | 규칙 (쓰기) | - |
| `handleKnowledge(DocumentOutboxJob, String)` | void | - | 규칙 (쓰기) | - |
| `handle(DocumentOutboxJob, String)` | void | - | 규칙 (쓰기) | - |
| `retry(DocumentOutboxJob)` | void | - | 규칙 (쓰기) | - |

### DocumentParseJobService / DocumentParseJobServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/job/service/DocumentParseJobService.java`](../../core/src/main/java/com/ekl/core/job/service/DocumentParseJobService.java)
- 역할: Each step is its own short transaction, so no lock or connection is held while the AI service parses.
- 주입받는 것: `DocumentParseJobBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `claim()` | Optional<DocumentOutboxJob> | - | 규칙 (쓰기) | - |
| `input(DocumentOutboxJob)` | Optional<DocumentOutboxJob.Input> | - | 있음 (readOnly = true) | - |
| `succeed(DocumentOutboxJob, ParsedDocument)` | void | - | 규칙 (쓰기) | - |
| `fail(DocumentOutboxJob, String, boolean)` | void | - | 규칙 (쓰기) | - |

### GraphExtractionService / GraphExtractionServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/job/service/GraphExtractionService.java`](../../core/src/main/java/com/ekl/core/job/service/GraphExtractionService.java)
- 역할: Like vector backfill: read and store are short transactions, the model call holds no connection.
- 주입받는 것: `GraphExtractionBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `next(List<UUID>)` | Optional<GraphExtractionJob> | - | 있음 (readOnly = true) | - |
| `complete(GraphExtractionJob, ExtractedGraph)` | boolean | Checks the model's graph again (types, names, indexes) and stores it; an invalid graph stores nothing. | 규칙 (쓰기) | - |

### JobOperationsService / JobOperationsServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/job/service/JobOperationsService.java`](../../core/src/main/java/com/ekl/core/job/service/JobOperationsService.java)
- 주입받는 것: `JobOperationsBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `available(RequestActor)` | boolean | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `dashboard(RequestActor)` | JobOperations.Dashboard | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Forbidden 403 |
| `find(RequestActor, UUID)` | JobOperations.Job | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Forbidden 403, NotFound 404 |
| `retry(RequestActor, UUID, String, JobOperations.Retry)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |

### KeywordTokenService / KeywordTokenServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/job/service/KeywordTokenService.java`](../../core/src/main/java/com/ekl/core/job/service/KeywordTokenService.java)
- 주입받는 것: `KeywordTokenBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `next(List<UUID>)` | Optional<PendingTokens> | - | 있음 (readOnly = true) | - |
| `complete(PendingTokens, Map<UUID, String>)` | boolean | - | 규칙 (쓰기) | - |

### VectorBackfillService / VectorBackfillServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/job/service/VectorBackfillService.java`](../../core/src/main/java/com/ekl/core/job/service/VectorBackfillService.java)
- 주입받는 것: `VectorBackfillBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `next(List<UUID>)` | Optional<PendingVectors> | - | 있음 (readOnly = true) | - |
| `complete(PendingVectors, Map<UUID, String>)` | boolean | - | 규칙 (쓰기) | - |

## BLO

### DocumentIndexBlo / DocumentIndexBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/DocumentIndexBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/DocumentIndexBlo.java)
- 주입받는 것: `DocumentIndexDao`, `DocumentDao`, `KnowledgeDao`, `JsonMapper`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `write(DocumentOutboxJob, Source, boolean, boolean)` | void | - | - |

### DocumentIndexJobBlo / DocumentIndexJobBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/DocumentIndexJobBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/DocumentIndexJobBlo.java)
- 역할: Outbox steps of an index job: claim, index or retire under the organization lock, retry.
- 주입받는 것: `OutboxDao`, `DocumentIndexDao`, `DocumentIndexBlo`, `CommandBlo`, `KnowledgeDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `claim(String, boolean)` | Optional<DocumentOutboxJob> | - | - |
| `handle(DocumentOutboxJob, String, boolean)` | void | - | - |
| `retry(DocumentOutboxJob)` | void | - | - |

### DocumentParseJobBlo / DocumentParseJobBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/DocumentParseJobBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/DocumentParseJobBlo.java)
- 역할: Outbox steps of a parse job: claim, read the input, record success or failure under the job's lease.
- 주입받는 것: `OutboxDao`, `DocumentParseJobDao`, `DocumentDao`, `JsonMapper`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `claim()` | Optional<DocumentOutboxJob> | - | - |
| `input(DocumentOutboxJob)` | Optional<DocumentOutboxJob.Input> | - | - |
| `succeed(DocumentOutboxJob, ParsedDocument)` | void | - | - |
| `fail(DocumentOutboxJob, String, boolean)` | void | - | - |

### GraphExtractionBlo / GraphExtractionBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/GraphExtractionBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/GraphExtractionBlo.java)
- 주입받는 것: `GraphExtractionDao`, `ObjectProvider<GraphExtractionPort>`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next(List<UUID>)` | Optional<GraphExtractionJob> | - | - |
| `complete(GraphExtractionJob, ExtractedGraph)` | boolean | Checks the model's graph again (types, names, indexes) and stores it; an invalid graph stores nothing. | - |

### JobOperationsBlo / JobOperationsBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/JobOperationsBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/JobOperationsBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `JobOperationsDao`, `OutboxDao`, `DocumentDao`, `IssueDao`, `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `available(SessionContext)` | boolean | - | - |
| `dashboard(SessionContext)` | JobOperations.Dashboard | - | Forbidden 403 |
| `find(SessionContext, UUID)` | JobOperations.Job | - | Forbidden 403, NotFound 404 |
| `retry(SessionContext, UUID, String, JobOperations.Retry)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |

### KeywordTokenBlo / KeywordTokenBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/KeywordTokenBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/KeywordTokenBlo.java)
- 주입받는 것: `DocumentIndexDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next(List<UUID>)` | Optional<PendingTokens> | - | - |
| `complete(PendingTokens, Map<UUID, String>)` | boolean | - | - |

### VectorBackfillBlo / VectorBackfillBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/job/blo/VectorBackfillBlo.java`](../../core/src/main/java/com/ekl/core/job/blo/VectorBackfillBlo.java)
- 주입받는 것: `DocumentIndexDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next(List<UUID>)` | Optional<PendingVectors> | - | - |
| `complete(PendingVectors, Map<UUID, String>)` | boolean | - | - |

## DAO

### DocumentIndexDao / DocumentIndexDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/job/dao/DocumentIndexDao.java`](../../core/src/main/java/com/ekl/core/job/dao/DocumentIndexDao.java)
- 주입받는 것: `JdbcClient`, `JsonMapper`
- 소유 표: knowledge.index_revisions
- Base: BaseDao
- [고유 SQL]: 9곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `organization(UUID)` | Optional<UUID> | - | - |
| `knowledgeOrganization(UUID)` | Optional<UUID> | - | - |
| `publishedKnowledgeSource(DocumentOutboxJob)` | Optional<Source> | - | - |
| `publishedSource(DocumentOutboxJob)` | Optional<Source> | - | - |
| `createRevision(UUID, Source, boolean)` | UUID | - | - |
| `writeKeywordIndex(DocumentOutboxJob, Source, UUID, List<Chunk>, boolean, boolean)` | void | Writes chunks of a revision. | - |
| `nextPendingTokens(List<UUID>)` | Optional<PendingTokens> | [S063] The oldest revision of a Kiwi pipeline whose chunks still need keyword tokens. | - |
| `completeTokens(PendingTokens, Map<UUID, String>)` | boolean | - | - |
| `retireKnowledge(UUID)` | void | - | - |
| `nextPendingVectors(List<UUID>)` | Optional<PendingVectors> | - | - |
| `completeVectors(PendingVectors, Map<UUID, String>)` | boolean | - | - |
| `supersedeInactive(UUID)` | void | - | - |
| `supersedeOtherKnowledgeRevisions(UUID)` | void | Other revisions of this knowledge version on the active pipeline are no longer searched. | - |

### DocumentParseJobDao / DocumentParseJobDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/job/dao/DocumentParseJobDao.java`](../../core/src/main/java/com/ekl/core/job/dao/DocumentParseJobDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `input(DocumentOutboxJob)` | Optional<DocumentOutboxJob.Input> | - | - |

### GraphExtractionDao / GraphExtractionDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/job/dao/GraphExtractionDao.java`](../../core/src/main/java/com/ekl/core/job/dao/GraphExtractionDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: knowledge.graph_relations
- Base: BaseDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next(List<UUID>, int)` | Optional<GraphExtractionJob> | - | - |
| `store(GraphExtractionJob, ExtractedGraph)` | boolean | Stores the graph for the revision; false when the revision was replaced or already extracted meanwhile. | - |
| `closeReplaced()` | int | Closes relations whose source revision was replaced, so search stops following them. | - |

### JobOperationsDao / JobOperationsDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/job/dao/JobOperationsDao.java`](../../core/src/main/java/com/ekl/core/job/dao/JobOperationsDao.java)
- 역할: The job and distribution dashboards: reads across the queue, resources and distributions.
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `recent(UUID)` | List<JobOperations.Job> | - | - |
| `find(UUID, UUID)` | Optional<JobOperations.Job> | - | - |
| `distributions(UUID)` | List<JobOperations.Distribution> | - | - |
| `documentIndexable(UUID, UUID)` | boolean | - | - |
| `knowledgePublished(UUID)` | boolean | - | - |
| `distributionRetryable(UUID)` | boolean | - | - |
| `knowledgeDraftPending(UUID)` | boolean | - | - |

## 작업자

### DocumentIndexScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/job/DocumentIndexScheduler.java`](../../core/src/main/java/com/ekl/core/job/DocumentIndexScheduler.java)
- 주입받는 것: `DocumentIndexService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

### DocumentParseScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/job/DocumentParseScheduler.java`](../../core/src/main/java/com/ekl/core/job/DocumentParseScheduler.java)
- 주입받는 것: `DocumentParseWorker`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

### DocumentParseWorker / DocumentParseWorkerImpl

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/job/DocumentParseWorker.java`](../../core/src/main/java/com/ekl/core/job/DocumentParseWorker.java)
- 역할: Parse worker: claims a job, reads the blob, calls the AI service outside any transaction and records the result.
- 주입받는 것: `DocumentParseJobService`, `DocumentParsingPort`, `BlobStore`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `processNext()` | void | - | - |

### GraphExtractionScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/job/GraphExtractionScheduler.java`](../../core/src/main/java/com/ekl/core/job/GraphExtractionScheduler.java)
- 역할: When the work runs; the work itself (no transaction, each database step its own Service call) is the flow.
- 주입받는 것: `GraphExtractionFlow`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

### KeywordTokenScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/job/KeywordTokenScheduler.java`](../../core/src/main/java/com/ekl/core/job/KeywordTokenScheduler.java)
- 역할: When the work runs; the work itself (no transaction, each database step its own Service call) is the flow.
- 주입받는 것: `KeywordTokenFlow`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

### VectorBackfillScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/job/VectorBackfillScheduler.java`](../../core/src/main/java/com/ekl/core/job/VectorBackfillScheduler.java)
- 역할: When the work runs; the work itself (no transaction, each database step its own Service call) is the flow.
- 주입받는 것: `VectorBackfillFlow`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| GraphExtractionJob | record | An index revision of a published document or knowledge version that has no graph yet. |
| GraphRelation | record | One row of the table. |
| IndexRevision | record | An index revision (system table: no organization column, no row version). |
| JobSummary | record |  |
