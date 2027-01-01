# common-document 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph BLO["BLO"]
    n0["DocumentBlo"]
    n1["DocumentCommandBlo"]
  end
  subgraph DAO["DAO"]
    n2["BlobDao"]
    n3["DocumentDao"]
  end
  subgraph other["다른 영역"]
    n4["AuthorizationBlo"]
    n5["CommandBlo"]
    n6["PolicyRegistrationBlo"]
  end
  n0 --> n3
  n1 --> n4
  n1 --> n2
  n1 --> n5
  n1 --> n3
  n1 --> n6
```

## 한눈에

| 계층 | 수 |
|---|---|
| BLO | 2 |
| DAO | 2 |

## BLO

### DocumentBlo / DocumentBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/document/blo/DocumentBlo.java`](../../core/src/main/java/com/ekl/common/document/blo/DocumentBlo.java)
- 주입받는 것: `DocumentDao`, `ResourcePermissions`, `ReadAudit`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findReadableVersions(UUID, ReadScope)` | List<DocumentVersionSummary> | - | - |
| `findReadable(UUID, ReadScope)` | Optional<DocumentSummary> | - | - |

### DocumentCommandBlo / DocumentCommandBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/document/blo/DocumentCommandBlo.java`](../../core/src/main/java/com/ekl/common/document/blo/DocumentCommandBlo.java)
- 주입받는 것: `AuthorizationBlo`, `PolicyRegistrationBlo`, `CommandBlo`, `BlobStore`, `DocumentDao`, `BlobDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `preview(SessionContext, DocumentChange.PolicyPreview)` | RegistrationPolicyPreview | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `create(SessionContext, String, DocumentChange.Create)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `addVersion(SessionContext, UUID, String, Long, DocumentChange.File)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `publish(SessionContext, UUID, UUID, String, Long)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |
| `unpublish(SessionContext, UUID, UUID, Long)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404 |
| `retire(SessionContext, UUID, DocumentChange.Retire)` | CommandResult | - | Forbidden 403, NotFound 404 |

## DAO

### BlobDao / BlobDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/document/dao/BlobDao.java`](../../core/src/main/java/com/ekl/common/document/dao/BlobDao.java)
- 역할: The owner of stored file records; document versions and raw VOC texts both point at one.
- 주입받는 것: `JdbcClient`
- 소유 표: intake.blobs
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `add(String, byte[], long, String, String, UUID)` | void | A new active file in zone. | - |

### DocumentDao / DocumentDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/document/dao/DocumentDao.java`](../../core/src/main/java/com/ekl/common/document/dao/DocumentDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: intake.documents
- Base: BaseDao
- [고유 SQL]: 5곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findSummary(ReadScope)` | Optional<DocumentSummary> | The document with its current version, under the decision. | - |
| `findVersions(ReadScope)` | List<DocumentVersionSummary> | - | - |
| `lock(UUID, UUID)` | Optional<LockedDocument> | - | - |
| `create(UUID, UUID, UUID, String)` | void | - | - |
| `addVersion(UUID, UUID, String, byte[], String, UUID)` | void | The next version of the document; its file is recorded first by BlobDao. | - |
| `replaceCurrent(UUID, UUID, long)` | void | - | - |
| `publishable(UUID, UUID)` | boolean | - | - |
| `publish(UUID, UUID, UUID, long)` | void | - | - |
| `unpublish(UUID, UUID, long)` | boolean | - | - |
| `retire(UUID, UUID, String, long)` | void | - | - |
| `resetFailedParse(UUID, UUID)` | boolean | A failed parse of the current version waits for the parser again. | - |
| `move(UUID, UUID)` | void | The document moves into another folder (policy change). | - |
| `transferBySuccession(UUID, UUID)` | void | Documents of the resolved succession items now belong to the successor. | - |
| `lockDepartment(UUID, UUID)` | Optional<UUID> | Locks the document row and gives its owner department (category decision). | - |
| `decideCategory(UUID, String, String, String, UUID)` | boolean | The confirmed category, when it still is expected. | - |
| `recordParse(UUID, UUID, String, String)` | void | The parse result of a pending version of a document in force (parse worker). | - |
| `activateIndex(UUID, UUID, UUID)` | void | The published version's new index revision is the one searched. | - |
| `adoptPipelineIndex(UUID, UUID)` | void | Index revisions this pipeline already built for the current content (and policy) become the searched ones. | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| Blob | record | A stored file: its key in the blob store, hash, size, type, zone (QUARANTINE, RAW_SENSITIVE, ...) and state. |
| DocumentParsingPort | interface |  |
| DocumentRow | record | A row of intake.documents as the base queries read it (disposed rows are never read). |
| DocumentSummary | record |  |
| DocumentVersionSummary | record |  |
| LockedDocument | record |  |
