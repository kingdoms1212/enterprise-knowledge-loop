# common-support 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph BLO["BLO"]
    n0["CommandBlo"]
    n1["IdempotencyBlo"]
  end
  subgraph DAO["DAO"]
    n2["CommandDao"]
    n3["OutboxDao"]
  end
  subgraph worker["작업자"]
    n4["BlobStore"]
  end
  n0 --> n2
  n0 --> n3
  n1 --> n2
```

## 한눈에

| 계층 | 수 |
|---|---|
| BLO | 2 |
| DAO | 2 |
| 작업자 | 1 |

## BLO

### CommandBlo / CommandBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/support/blo/CommandBlo.java`](../../core/src/main/java/com/ekl/common/support/blo/CommandBlo.java)
- 주입받는 것: `CommandDao`, `OutboxDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lockOrganization(UUID)` | void | - | Unavailable 503 |
| `lockOrganizationForQuery(UUID)` | void | - | Unavailable 503 |
| `lockWork(UUID)` | void | - | Unavailable 503 |
| `bumpPolicyEpoch(UUID)` | void | - | - |
| `enqueue(String, UUID, long, String, UUID, UUID)` | UUID | - | - |
| `once(SessionContext, String, String, byte[], int, Supplier<CommandResult>)` | CommandResult | - | Conflict 409 |
| `locked(SessionContext, CommandLock, Supplier<T>, Consumer<T>, ToLongFunction<T>, Long)` | T | The fixed order of a command on one row: the organization lock, then the row (locked and read by row, which throws its own 404), then access (throws 404 or 403), then the version check (422 without a version, 409 when it differs). | - |

### IdempotencyBlo / IdempotencyBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/support/blo/IdempotencyBlo.java`](../../core/src/main/java/com/ekl/common/support/blo/IdempotencyBlo.java)
- 주입받는 것: `CommandDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findMatchingResponseStatus(UUID, String, String, byte[])` | Optional<Integer> | - | - |

## DAO

### CommandDao / CommandDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/support/dao/CommandDao.java`](../../core/src/main/java/com/ekl/common/support/dao/CommandDao.java)
- 역할: The search-eligibility gate and work locks (advisory, no table), the organization's policy epoch and the idempotency keys of commands.
- 주입받는 것: `JdbcClient`, `String`
- 소유 표: ops.idempotency_keys
- Base: BaseDao
- [고유 SQL]: 3곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lockOrganization(UUID)` | void | Search-eligibility gate (design 6.4.8): exclusive for permission, publication and pipeline changes. | Unavailable 503 |
| `lockOrganizationForQuery(UUID)` | void | - | Unavailable 503 |
| `lockWork(UUID)` | void | - | Unavailable 503 |
| `bumpPolicyEpoch(UUID)` | void | - | - |
| `claim(SessionContext, String, String, byte[])` | boolean | - | - |
| `replay(SessionContext, String, String, byte[])` | CommandResult | - | Conflict 409 |
| `complete(SessionContext, String, String, int, CommandResult)` | void | - | - |
| `findMatchingResponseStatus(UUID, String, String, byte[])` | Optional<Integer> | - | - |

### OutboxDao / OutboxDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/support/dao/OutboxDao.java`](../../core/src/main/java/com/ekl/common/support/dao/OutboxDao.java)
- 역할: The owner of the job queue ops.outbox: every enqueue, lease, finish and retry of a job is here.
- 주입받는 것: `JdbcClient`
- 소유 표: ops.outbox
- Base: BaseDao
- [고유 SQL]: 12곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `enqueue(String, UUID, long, String, UUID, UUID)` | UUID | - | - |
| `claim(String)` | Optional<DocumentOutboxJob> | Leases the next document job of eventType (60 seconds). | - |
| `claimKnowledge(String)` | Optional<DocumentOutboxJob> | Leases the next knowledge version job of eventType. | - |
| `lockLease(DocumentOutboxJob)` | boolean | Locks the job while this worker still holds its lease. | - |
| `finish(DocumentOutboxJob, String, String)` | void | - | - |
| `lock(UUID)` | Optional<OutboxEvent> | Locks the job row; empty when there is none. | - |
| `requeue(UUID)` | void | A failed job runs again from its first attempt (manual retry). | - |
| `claimVoiceIntake()` | Optional<OutboxLease> | - | - |
| `lockVoiceLease(OutboxLease)` | boolean | - | - |
| `finishVoiceIntake(OutboxLease, String, String)` | void | - | - |
| `retryVoiceIntakeLater(OutboxLease, String)` | void | - | - |
| `claimKnowledgeDraft()` | Optional<RequestedDraft> | Takes the next requested draft for a while (RUNNING with a lease); an expired lease may be taken over. | - |
| `lockKnowledgeDraftLease(RequestedDraft)` | boolean | Locks the job if this server still holds its lease. | - |
| `finishKnowledgeDraft(UUID)` | void | - | - |
| `failKnowledgeDraft(UUID, String)` | void | - | - |
| `completeKnowledgeDraftRequests(UUID)` | void | Requested knowledge drafts of the issue that have not run are done (the handler asked for one again). | - |
| `succeedDistribution(UUID)` | void | The distribution delivery job is done (every recipient was tried). | - |
| `failDistribution(UUID, String)` | void | The distribution delivery job failed; it waits and runs again until its attempts are used up. | - |
| `enqueuePipelineReindex(SessionContext)` | void | - | - |
| `enqueueCandidateIndex(SessionContext, UUID)` | void | Index jobs that build revisions with a candidate pipeline next to the active index (never published). | - |

## 작업자

### BlobStore / LocalBlobStore

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/common/support/blob/BlobStore.java`](../../core/src/main/java/com/ekl/common/support/blob/BlobStore.java)
- 역할: Where uploaded originals and raw sensitive text are kept.
- 주입받는 것: `String`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `store(byte[])` | String | Stores the bytes under a new key; inside a transaction, removed again if that transaction rolls back. | - |
| `read(String, int)` | byte[] | The stored bytes, at most maxBytes (an IOException beyond that). | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| CommandLock | enum | Which organization lock a command takes first (CommandBlo.locked). |
| DocumentOutboxJob | record | A claimed outbox job. |
| IdempotencyKey | record | A command's idempotency key: actor, operation and key; the actor's own row, so no organization column. |
| OutboxEvent | record | One row of the job queue ops.outbox (an event waiting for, running in or done by a worker). |
| OutboxLease | record | A job this server leased from the queue: its aggregate, lease and attempts so far (this one included). |
| RequestedDraft | record | [S073] lease: this server holds the job until then; attempts: claims so far, this one included. |
