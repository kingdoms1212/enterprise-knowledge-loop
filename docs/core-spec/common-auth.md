# common-auth 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["SessionController"]
  end
  subgraph Service["Service"]
    n1["LoginService"]
  end
  subgraph BLO["BLO"]
    n2["LoginBlo"]
  end
  subgraph DAO["DAO"]
    n3["AccountQueryDao"]
    n4["AuthDao"]
    n5["LoginDao"]
  end
  subgraph worker["작업자"]
    n6["CoreSecurity"]
  end
  n2 --> n3
  n2 --> n4
  n2 --> n5
  n1 --> n2
  n0 --> n1
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 1 |
| Service | 1 |
| BLO | 1 |
| DAO | 3 |
| 작업자 | 1 |

## Controller

### SessionController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/common/auth/controller/SessionController.java`](../../core/src/main/java/com/ekl/common/auth/controller/SessionController.java)
- 주입받는 것: `LoginService`, `SecurityContextRepository`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/authentication/providers` | providers | - | List<Provider> | - |
| GET `/api/v1/authentication/csrf` | csrf | - | CsrfToken | - |
| POST `/api/v1/sessions` | login | LoginRequest | SessionContextResponse | - |
| GET `/api/v1/me` | me | - | SessionContextResponse | - |
| GET `/api/v1/me/assignments` | assignments | - | List<AssignmentSummaryResponse> | - |
| PUT `/api/v1/sessions/current/assignment` | selectAssignment | AssignmentRequest | SessionContextResponse | - |
| DELETE `/api/v1/sessions/current` | logout | - | void | - |

## Service

### LoginService / LoginServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/auth/service/LoginService.java`](../../core/src/main/java/com/ekl/common/auth/service/LoginService.java)
- 주입받는 것: `LoginBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `authenticate(UUID, String, String)` | LoginIdentity | - | 있음 (noRollbackFor = BusinessException) | TooManyRequests 429, Unauthorized 401 |
| `openSession(String, LoginIdentity)` | SessionContext | - | 규칙 (쓰기) | Unauthorized 401 |
| `current(String, UUID)` | SessionContext | The context usually comes from Redis; a short read transaction like every Service read (owner's decision). | 있음 (readOnly = true) | - |
| `current(RequestActor)` | SessionContext | - | 규칙 (쓰기) | - |
| `assignments(String, UUID)` | List<AssignmentSummary> | - | 있음 (readOnly = true) | - |
| `selectAssignment(String, UUID, UUID, long)` | SessionContext | - | 있음 (readOnly = true) | BadRequest 400, Conflict 409, Forbidden 403, Unauthorized 401 |
| `recheckDepartment(UUID)` | int | After Core changed a department: its people's sessions are checked against the database on their next request. | 있음 (readOnly = true) | - |
| `recheckAccounts(Collection<UUID>)` | int | Assignment or department changed for these accounts (daily HR sync, an admin change): their sessions are checked against the database on the next request. | 있음 (readOnly = true) | - |
| `endSessions(Collection<UUID>)` | int | The accounts left, were disabled or had their password or roles reset: every session of theirs ends now, on every server. | 있음 (readOnly = true) | - |

## BLO

### LoginBlo / LoginBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/auth/blo/LoginBlo.java`](../../core/src/main/java/com/ekl/common/auth/blo/LoginBlo.java)
- 주입받는 것: `LoginDao`, `AccountQueryDao`, `SessionStore`, `CurrentSession`, `AuthDao`, `PasswordEncoder`, `int`, `long`, `long`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `authenticate(UUID, String, String)` | Optional<LoginIdentity> | - | TooManyRequests 429 |
| `openSession(String, LoginIdentity)` | SessionContext | - | Unauthorized 401 |
| `current(String, UUID)` | SessionContext | The session context; the lookup itself is the framework's (CurrentSession). | - |
| `assignments(String, UUID)` | List<AssignmentSummary> | - | - |
| `selectAssignment(String, UUID, UUID, long)` | SessionContext | - | BadRequest 400, Conflict 409, Forbidden 403, Unauthorized 401 |
| `recheckDepartment(UUID)` | int | Marks the sessions of everyone assigned to the department for a database check on their next request. | - |
| `recheckAccounts(Collection<UUID>)` | int | - | - |
| `endSessions(Collection<UUID>)` | int | - | - |

## DAO

### AccountQueryDao / AccountQueryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/auth/dao/AccountQueryDao.java`](../../core/src/main/java/com/ekl/common/auth/dao/AccountQueryDao.java)
- 역할: Also the framework's SessionValidator: the database check of a stale session context.
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findLocalCredential(UUID, String)` | Optional<AccountCredential> | - | - |
| `validContext(UUID, UUID, long, UUID)` | Optional<SessionContext> | The account, employment and assignment as the database has them now, or empty when the account is inactive, the employment ended or authVersion is no longer the account's. | - |
| `accountsAssignedTo(UUID)` | List<UUID> | Accounts with an assignment in this department (sessions to check again after the department changed). | - |

### AuthDao / AuthDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/auth/dao/AuthDao.java`](../../core/src/main/java/com/ekl/common/auth/dao/AuthDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findActiveAssignments(UUID, UUID)` | List<AssignmentSummary> | - | - |
| `findActiveAssignments(UUID, UUID, UUID)` | List<AssignmentSummary> | - | - |

### LoginDao / LoginDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/auth/dao/LoginDao.java`](../../core/src/main/java/com/ekl/common/auth/dao/LoginDao.java)
- 역할: The owner of failed sign-in counts.
- 주입받는 것: `JdbcClient`
- 소유 표: iam.login_attempts
- Base: BaseDao
- [고유 SQL]: 2곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `locked(UUID, byte[])` | boolean | True while sign-in for this subject is temporarily locked after repeated failures. | - |
| `recordFailure(UUID, byte[], int, long, long)` | void | - | - |
| `clearFailures(UUID, byte[])` | void | - | - |

## 작업자

### CoreSecurity

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/common/auth/CoreSecurity.java`](../../core/src/main/java/com/ekl/common/auth/CoreSecurity.java)

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AccountCredential | record |  |
| AssignmentSummary | record |  |
| LoginAttempt | record | Failed sign-ins per subject (no id or row version: one row per organization and subject hash). |
| LoginIdentity | record |  |
