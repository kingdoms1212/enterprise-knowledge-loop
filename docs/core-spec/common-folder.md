# common-folder 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["FolderCommandController"]
  end
  subgraph Service["Service"]
    n1["FolderService"]
  end
  subgraph BLO["BLO"]
    n2["FolderBlo"]
    n3["FolderCommandBlo"]
  end
  subgraph DAO["DAO"]
    n4["FolderDao"]
  end
  subgraph other["다른 영역"]
    n5["AclDao"]
    n6["AuthorizationBlo"]
    n7["CommandBlo"]
    n8["PolicyRegistrationBlo"]
  end
  n2 --> n4
  n3 --> n5
  n3 --> n6
  n3 --> n7
  n3 --> n4
  n3 --> n8
  n0 --> n1
  n1 --> n2
  n1 --> n3
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| Service | 1 |
| BLO | 2 |
| DAO | 1 |

## Controller

### FolderCommandController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/common/folder/controller/FolderCommandController.java`](../../core/src/main/java/com/ekl/common/folder/controller/FolderCommandController.java)
- 주입받는 것: `FolderService`
- 기본 경로: `/api/v1/document-folders`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/document-folders` | create | FolderChangeCreateRequest | Map<String, Object> | - |
| PATCH `/api/v1/document-folders/{id}` | rename | FolderChangeRenameRequest | Map<String, Object> | - |
| DELETE `/api/v1/document-folders/{id}` | archive | - | void | - |

## Service

### FolderService / FolderServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/folder/service/FolderService.java`](../../core/src/main/java/com/ekl/common/folder/service/FolderService.java)
- 역할: The folder object's Service: the base reads (BaseService) and the folder's own commands.
- 주입받는 것: `CurrentSession`, `FolderBlo`, `FolderCommandBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `create(RequestActor, String, FolderChange.Create)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `rename(RequestActor, UUID, FolderChange.Rename)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404 |
| `archive(RequestActor, UUID)` | void | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |

## BLO

### FolderBlo / FolderBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/folder/blo/FolderBlo.java`](../../core/src/main/java/com/ekl/common/folder/blo/FolderBlo.java)
- 역할: The base reads of FolderSummary rows (the template does them; see BaseBloImpl).
- 주입받는 것: `FolderDao`, `ResourcePermissions`, `ReadAudit`

### FolderCommandBlo / FolderCommandBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/folder/blo/FolderCommandBlo.java`](../../core/src/main/java/com/ekl/common/folder/blo/FolderCommandBlo.java)
- 주입받는 것: `AuthorizationBlo`, `PolicyRegistrationBlo`, `FolderDao`, `AclDao`, `CommandBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `create(SessionContext, String, FolderChange.Create)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503, Unprocessable 422 |
| `rename(SessionContext, UUID, FolderChange.Rename)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404 |
| `archive(SessionContext, UUID)` | void | - | Conflict 409, Forbidden 403, NotFound 404, Unavailable 503 |

## DAO

### FolderDao / FolderDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/folder/dao/FolderDao.java`](../../core/src/main/java/com/ekl/common/folder/dao/FolderDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: intake.document_folders
- Base: BaseDao
- [고유 SQL]: 2곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `lock(UUID, UUID)` | Optional<LockedFolder> | - | - |
| `add(UUID, UUID, UUID, UUID, String, UUID)` | void | - | - |
| `rename(UUID, String)` | void | - | - |
| `move(UUID, UUID)` | void | The folder moves under another parent (policy change). | - |
| `archiveEmpty(UUID, UUID)` | boolean | - | - |
| `deferTreeChecks(boolean)` | void | Folder parent and document folder keys are checked at the end of the statement group while a department's tree moves to its successor (deferred), and at once again after it (immediate). | - |
| `transferBySuccession(UUID, UUID)` | void | Folders of the resolved succession items now belong to the successor. | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| FolderSummary | record |  |
| LockedFolder | record |  |
