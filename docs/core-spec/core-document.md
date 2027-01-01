# core-document 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["DocumentCategoryController"]
    n1["DocumentCommandController"]
    n2["DocumentController"]
    n3["DocumentLibraryController"]
  end
  subgraph flow["flow"]
    n4["DocumentCategoryFlow"]
  end
  subgraph Service["Service"]
    n5["DocumentCategoryService"]
    n6["DocumentService"]
  end
  subgraph BLO["BLO"]
    n7["DocumentCategoryBlo"]
    n8["DocumentLibraryBlo"]
  end
  subgraph DAO["DAO"]
    n9["DocumentCategoryDao"]
    n10["DocumentLibraryDao"]
  end
  subgraph worker["작업자"]
    n11["DocumentCategoryScheduler"]
  end
  subgraph other["다른 영역"]
    n12["AclBlo"]
    n13["AuditBlo"]
    n14["AuditDao"]
    n15["AuthorizationBlo"]
    n16["DocumentBlo"]
    n17["DocumentCommandBlo"]
    n18["DocumentDao"]
  end
  n7 --> n14
  n7 --> n15
  n7 --> n9
  n7 --> n18
  n7 --> n8
  n0 --> n5
  n4 --> n5
  n11 --> n4
  n5 --> n7
  n1 --> n6
  n2 --> n6
  n8 --> n15
  n8 --> n10
  n3 --> n6
  n6 --> n12
  n6 --> n13
  n6 --> n15
  n6 --> n16
  n6 --> n7
  n6 --> n17
  n6 --> n8
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 4 |
| flow | 1 |
| Service | 2 |
| BLO | 2 |
| DAO | 2 |
| 작업자 | 1 |

## Controller

### DocumentCategoryController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/document/controller/DocumentCategoryController.java`](../../core/src/main/java/com/ekl/core/document/controller/DocumentCategoryController.java)
- 주입받는 것: `DocumentCategoryService`
- 기본 경로: `/api/v1/documents`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/documents/{id}/category` | decide | Input | DocumentCategoryViewResponse | - |

### DocumentCommandController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/document/controller/DocumentCommandController.java`](../../core/src/main/java/com/ekl/core/document/controller/DocumentCommandController.java)
- 주입받는 것: `DocumentService`
- 기본 경로: `/api/v1/documents`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/documents/policy-preview` | preview | DocumentChangePolicyPreviewRequest | RegistrationPolicyPreviewResponse | - |
| POST `/api/v1/documentsconsumes = MediaType.MULTIPART_FORM_DATA_VALUE` | create | - | Map<String, Object> | - |
| POST `/api/v1/documents/{id}/versions` | addVersion | - | Map<String, Object> | - |
| POST `/api/v1/documents/{id}/versions/{version}/publish` | publish | DocumentChangePublishRequest | Map<String, Object> | - |
| POST `/api/v1/documents/{id}/retire` | retire | DocumentChangeRetireRequest | Map<String, Object> | - |
| POST `/api/v1/documents/{id}/versions/{version}/unpublish` | unpublish | DocumentChangePublishRequest | Map<String, Object> | - |

### DocumentController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/document/controller/DocumentController.java`](../../core/src/main/java/com/ekl/core/document/controller/DocumentController.java)
- 주입받는 것: `DocumentService`
- 기본 경로: `/api/v1/documents`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/documents/{id}` | detail | - | ResponseEntity<DocumentDetailResponse> | - |

### DocumentLibraryController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/core/document/controller/DocumentLibraryController.java`](../../core/src/main/java/com/ekl/core/document/controller/DocumentLibraryController.java)
- 주입받는 것: `DocumentService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/documents` | documents | - | CursorPage<DocumentLibraryDocumentRowResponse> | - |
| GET `/api/v1/document-folders` | folders | - | CursorPage<DocumentLibraryFolderRowResponse> | - |
| GET `/api/v1/document-library/capabilities` | capabilities | - | DocumentLibraryCapabilitiesResponse | - |

## flow

### DocumentCategoryFlow / DocumentCategoryFlowImpl

- 계층: flow
- 원본: [`core/src/main/java/com/ekl/core/document/flow/DocumentCategoryFlow.java`](../../core/src/main/java/com/ekl/core/document/flow/DocumentCategoryFlow.java)
- 역할: The category suggestion of one parsed version: no transaction here; each database step is its own Service call.
- 주입받는 것: `DocumentCategoryService`, `ObjectProvider<DocumentCategoryPort>`, `String`, `ClusterMarks`, `ClusterPermits`, `ClusterSettings`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `runNext()` | boolean | Takes the next version no server works on, asks the model and stores the suggestion. | - |
| `suggest(DocumentCategory.Job)` | DocumentCategoryPort.CategorySuggestion | The model step alone (no database). | - |

## Service

### DocumentCategoryService / DocumentCategoryServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/document/service/DocumentCategoryService.java`](../../core/src/main/java/com/ekl/core/document/service/DocumentCategoryService.java)
- 역할: Like graph extraction: read and store are short transactions, the model call holds no connection.
- 주입받는 것: `DocumentCategoryBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `next(List<UUID>)` | Optional<DocumentCategory.Job> | - | 있음 (readOnly = true) | - |
| `store(DocumentCategory.Job, DocumentCategoryPort.CategorySuggestion)` | boolean | - | 규칙 (쓰기) | - |
| `decide(RequestActor, UUID, DocumentCategory.Decision)` | DocumentCategory.View | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |

### DocumentService / DocumentServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/core/document/service/DocumentService.java`](../../core/src/main/java/com/ekl/core/document/service/DocumentService.java)
- 역할: The document object's Service: the base reads (BaseService) and the document's own commands, detail and library screens.
- 주입받는 것: `CurrentSession`, `DocumentBlo`, `AuthorizationBlo`, `AclBlo`, `AuditBlo`, `DocumentLibraryBlo`, `DocumentCategoryBlo`, `DocumentCommandBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `findDocument(String, UUID, UUID)` | Optional<DocumentDetail> | - | 있음 (isolation = REPEATABLE_READ) | - |
| `listDocuments(RequestActor, DocumentLibrary.View, UUID, String, int)` | CursorPage<DocumentLibrary.DocumentRow> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `listFolders(RequestActor, UUID, UUID, String, int)` | CursorPage<DocumentLibrary.FolderRow> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `capabilities(RequestActor)` | DocumentLibrary.Capabilities | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `preview(RequestActor, DocumentChange.PolicyPreview)` | RegistrationPolicyPreview | - | 있음 (isolation = org.springframework.transaction.annotation.REPEATABLE_READ) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `create(RequestActor, String, DocumentChange.Create)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `addVersion(RequestActor, UUID, String, Long, DocumentChange.File)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `publish(RequestActor, UUID, UUID, String, Long)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |
| `unpublish(RequestActor, UUID, UUID, Long)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404 |
| `retire(RequestActor, UUID, DocumentChange.Retire)` | CommandResult | - | 규칙 (쓰기) | Forbidden 403, NotFound 404 |

## BLO

### DocumentCategoryBlo / DocumentCategoryBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/document/blo/DocumentCategoryBlo.java`](../../core/src/main/java/com/ekl/core/document/blo/DocumentCategoryBlo.java)
- 역할: The model suggests a category for each parsed current version; a person confirms the document's category.
- 주입받는 것: `DocumentCategoryDao`, `DocumentDao`, `AuditDao`, `ObjectProvider<DocumentCategoryPort>`, `AuthorizationBlo`, `DocumentLibraryBlo`, `JsonMapper`, `String`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next(List<UUID>)` | Optional<DocumentCategory.Job> | - | - |
| `store(DocumentCategory.Job, DocumentCategoryPort.CategorySuggestion)` | boolean | - | - |
| `view(SessionContext, UUID, UUID, boolean)` | Optional<DocumentCategory.View> | The category part of a document a caller may already read (the caller checked read permission). | - |
| `decide(SessionContext, UUID, DocumentCategory.Decision)` | DocumentCategory.View | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |

### DocumentLibraryBlo / DocumentLibraryBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/core/document/blo/DocumentLibraryBlo.java`](../../core/src/main/java/com/ekl/core/document/blo/DocumentLibraryBlo.java)
- 역할: The library lists.
- 주입받는 것: `DocumentLibraryDao`, `AuthorizationBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `listDocuments(SessionContext, DocumentLibrary.View, UUID, String, int)` | CursorPage<DocumentLibrary.DocumentRow> | - | - |
| `listFolders(SessionContext, UUID, UUID, String, int)` | CursorPage<DocumentLibrary.FolderRow> | - | - |
| `capabilities(SessionContext)` | DocumentLibrary.Capabilities | - | - |
| `ownsDocument(SessionContext, UUID)` | boolean | The signed-in user uploaded the document (may withdraw it even without the manage role). | - |
| `emergencyUntil(SessionContext, UUID)` | Optional<OffsetDateTime> | End of the user's active emergency access to the document, if any. | - |

## DAO

### DocumentCategoryDao / DocumentCategoryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/document/dao/DocumentCategoryDao.java`](../../core/src/main/java/com/ekl/core/document/dao/DocumentCategoryDao.java)
- 역할: The owner of category suggestions; the confirmed category is written by the document owner DAO.
- 주입받는 것: `JdbcClient`
- 소유 표: intake.document_category_suggestions
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `next(List<UUID>, int)` | Optional<DocumentCategory.Job> | The oldest parsed current version of a live document without a suggestion, its text cut at maxText. | - |
| `store(DocumentCategory.Job, DocumentCategoryPort.CategorySuggestion)` | boolean | Stores the suggestion; false when the version is no longer current or already has one. | - |
| `confirmed(UUID)` | Optional<String> | - | - |
| `currentSuggestion(UUID)` | Optional<DocumentCategory.Suggestion> | - | - |
| `view(UUID)` | Optional<DocumentCategory.View> | - | - |

### DocumentLibraryDao / DocumentLibraryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/core/document/dao/DocumentLibraryDao.java`](../../core/src/main/java/com/ekl/core/document/dao/DocumentLibraryDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `department(SessionContext)` | Optional<UUID> | - | - |
| `ownsDocument(SessionContext, UUID)` | boolean | - | - |
| `emergencyUntil(SessionContext, UUID)` | Optional<OffsetDateTime> | - | - |
| `documents(SessionContext, UUID, DocumentLibrary.View, UUID, DocumentLibraryCursor, int, ReadAccess)` | List<DocumentEntry> | One page of documents the READ filter allows, newest first, with their summary and policy columns. | - |
| `folders(UUID, UUID, UUID, UUID, int, ReadAccess, ReadAccess)` | List<FolderEntry> | One page of folders the READ filter allows, by id. | - |

## 작업자

### DocumentCategoryScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/document/DocumentCategoryScheduler.java`](../../core/src/main/java/com/ekl/core/document/DocumentCategoryScheduler.java)
- 역할: When the work runs; the work itself (no transaction, each database step its own Service call) is the flow.
- 주입받는 것: `DocumentCategoryFlow`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `poll()` | void | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| DocumentCategorySuggestion | record | The category the model suggested for one document version; it never becomes the category by itself. |
| DocumentDetail | record | emergencyUntil is set only while the caller reads through an approved emergency grant (3.15.3). |
| DocumentEntry | record |  |
| DocumentLibraryCursor | record |  |
| FolderEntry | record |  |
