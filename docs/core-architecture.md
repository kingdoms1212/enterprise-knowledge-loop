# Core 설계 문서

업무 Core(`core/`)의 코드가 어떤 규칙으로 짜여 있는지 적은 문서입니다. 규칙마다 그것을 지키게 하는 구조 시험
(`core/src/test/java/com/ekl/architecture/`)을 같이 적었습니다. 클래스 하나하나의 역할과 메서드는
[Core 클래스 명세서](core-spec/README.md)에 있습니다.

## 목차

1. [패키지 세 층](#1-패키지-세-층)
2. [계층 규칙](#2-계층-규칙)
3. [인터페이스와 조합, 상속은 기술 공통층에만](#3-인터페이스와-조합-상속은-기술-공통층에만)
4. [DAO Base 구조](#4-dao-base-구조)
5. [명령 순서: CommandBlo](#5-명령-순서-commandblo)
6. [업무 예외와 HTTP 변환 한 곳](#6-업무-예외와-http-변환-한-곳)
7. [예외 로그와 요청 추적 id](#7-예외-로그와-요청-추적-id)
8. [DTO와 Converter](#8-dto와-converter)
9. [목록 한 쪽: framework/page](#9-목록-한-쪽-frameworkpage)
10. [세션](#10-세션)
11. [검색 질의: 짧은 트랜잭션 4단계](#11-검색-질의-짧은-트랜잭션-4단계)
12. [업무 패키지 사이 순환 금지](#12-업무-패키지-사이-순환-금지)
13. [구조 시험 목록](#13-구조-시험-목록)
14. [기본 CRUD 템플릿: BaseService·BaseBlo](#14-기본-crud-템플릿-baseservicebaseblo)
15. [트랜잭션·로그 AOP: Service 인터페이스 경계](#15-트랜잭션로그-aop-service-인터페이스-경계)
16. [트랜잭션 없는 흐름: flow 패키지](#16-트랜잭션-없는-흐름-flow-패키지)

## 1. 패키지 세 층

```mermaid
flowchart TB
  subgraph core["com.ekl.core — EKL 업무"]
    issue["issue"] --- knowledge["knowledge"] --- distribution["distribution"] --- retrieval["retrieval"]
    job["job"] --- assistant["assistant"] --- feedback["feedback"] --- ai["ai"]
  end
  subgraph common["com.ekl.common — 여러 업무가 함께 쓰는 기능"]
    acl["acl(권한)"] --- auth["auth(로그인)"] --- document["document"] --- folder["folder"]
    organization["organization"] --- audit["audit"] --- support["support(명령·멱등·대기열)"]
  end
  subgraph framework["com.ekl.framework — 업무를 모르는 기술 기반"]
    dao["dao(Base)"] --- exception["exception"] --- session["session"] --- page["page"]
    logging["logging"] --- web["web"] --- cluster["cluster·ratelimit·batch"]
  end
  core --> common --> framework
  core --> framework
```

| 층 | 들어가는 것 | 지키는 것 |
|---|---|---|
| `framework` | DAO Base, 업무 예외, 세션, 페이지, 로그, 웹 오류 변환, 서버 여러 대 조율 | 업무 이름(이슈·지식·권한 등)을 모른다 |
| `common` | 권한·로그인·문서·폴더·조직·감사·명령 실행처럼 여러 업무가 기대는 기능 | `core`를 모른다 |
| `core` | VOC 이슈·지식·배포·검색·작업자 등 EKL 업무 | `common`과 `framework`를 쓴다 |

각 업무 패키지 안은 `controller/ service/ blo/ dao/`와 모델(패키지 바로 아래 record)로 나뉩니다. 모델을 기다리는 등 트랜잭션이
걸리면 안 되는 일만 `flow/`에 따로 둡니다([16절](#16-트랜잭션-없는-흐름-flow-패키지)).

## 2. 계층 규칙

```mermaid
flowchart TB
  C["Controller<br/>요청·응답 DTO ⇄ Converter ⇄ 모델"]
  FL["flow<br/>트랜잭션 없음<br/>Service 단계와 모델 호출의 순서"]
  S["Service<br/>트랜잭션·세션은 여기서만<br/>여러 BLO를 조합"]
  B["BLO<br/>업무 규칙<br/>트랜잭션을 열지 않음"]
  D["DAO<br/>SQL(JdbcClient)<br/>framework/dao Base 상속"]
  C --> S --> B --> D
  C --> FL --> S
  S -. "부르지 않음" .-x S2["다른 Service"]
  B -. "부르지 않음" .-x S
```

Controller → Service → BLO → DAO 계층은 사용자가 입사 전부터 익숙했던 스프링 구조이고 이전 회사도 같은 방식입니다.

- **트랜잭션과 세션은 Service에서만** 엽니다. Service 인터페이스 경계에 AOP로 기본 규칙이 걸립니다([15절](#15-트랜잭션로그-aop-service-인터페이스-경계)).
  BLO와 DAO는 트랜잭션을 열지 않습니다.
- **Service는 다른 Service를 부르지 않습니다.** 여러 BLO를 조합해 한 트랜잭션 안에서 일을 끝냅니다.
- **BLO는 Service를 부르지 않습니다.** BLO가 Service를 부르면 트랜잭션 경계가 BLO 안에서 다시 열려 꼬이기 때문입니다.
- Service·BLO·DAO는 모두 **인터페이스와 `XxxImpl` 구현** 한 쌍입니다. 구현 클래스는 패키지 밖에서 보이지 않습니다.
- 계층 사이에 오가는 값은 모델 패키지 바로 아래의 record입니다. 다른 객체의 인터페이스 안에 넣은 중첩 타입은 쓰지 않습니다.

## 3. 인터페이스와 조합, 상속은 기술 공통층에만

업무 클래스(Service·BLO·DAO 구현, 작업자)는 다른 빈을 **인터페이스로 주입받아 조합**합니다. 상속은 기술 공통층의
Base에만 씁니다: DAO Base(`BaseDao`·`QueryDao`·`AppendOnlyDao`)와 기본 CRUD 템플릿(`BaseServiceImpl`·`BaseCrudServiceImpl`·
`BaseBloImpl`·`BaseCrudBloImpl`, [14절](#14-기본-crud-템플릿-baseservicebaseblo)).

| 대상 | 방식 | 예 |
|---|---|---|
| 원본 파일 저장 | 인터페이스 `BlobStore`, 구현 `LocalBlobStore`(패키지 안) | 문서·VOC 원문 |
| 지금 세션 | 인터페이스 `CurrentSession`, 구현 `StoredCurrentSession`(Redis 세션 저장소 위) | Service 26곳 |
| 명령 순서 | 인터페이스 `CommandBlo.locked(...)` 주입 | BLO 9개 18곳 |
| 검색 단계 도우미 | `QueryCandidates`·`QuerySelection`·`QueryFinish`·`QueryChecks` 인터페이스 + `Impl`, 모델 호출은 flow의 `QueryModels` | `DocumentQueryBloImpl`, `DocumentQueryFlowImpl` |
| 정해진 시각 작업 | 인터페이스 `BatchRunner`, 구현 `ClusterBatchRunner`(작업을 이름으로 찾아 한 대만 실행) | 예약 작업 3개 |
| 아래 영역이 위 영역에 맡기는 일 | 아래 영역이 인터페이스(포트)를 정하고 위 영역 DAO가 구현 | [12절](#12-업무-패키지-사이-순환-금지) |

구조 시험: `business-inheritance`(service·blo 클래스는 framework의 Base 템플릿만 상속),
`concrete-injection`(업무 클래스 생성자에 `com.ekl` 빈 구현 클래스를 받지 않음).

## 4. DAO Base 구조

```text
TableAccess<T>            표·칸 목록(시작할 때 DB에서 읽어 확인)·기본 SQL·행 매핑
├─ BaseDao<T>             표 하나의 주인: findById·findReadable·목록·insert·updateVersioned·delete·lockForUpdate
└─ AppendOnlyDao<T>       추가만 되는 표(감사·이력·결재 기록): 넣기와 읽기만
QueryDao                  표를 갖지 않는 조회 전용: 여러 표를 엮는 화면 목록. 쓰기·for update는 실행 전에 거절
```

- **표 하나에 쓰는 DAO는 하나**입니다(소유 DAO). 시작할 때 `TableCatalog`가 두 DAO가 같은 표를 맡았는지, 없는 표를 맡았는지,
  record 칸과 표 칸이 어긋나는지 확인해 어긋나면 서버가 뜨지 않습니다.
- 기본 넣기·수정·삭제·upsert는 Base(`TableWriter`·`Values`)로 씁니다. Base로 말할 수 없는 SQL(다른 표에서 골라 넣기, 다른 표와
  엮어 고치기, case, CTE 등)은 바로 위에 `// [고유 SQL] <이유>`를 적습니다.
- 권한이 걸린 표의 읽기는 `ReadScope`(조직·권한 조건)를 받아 SQL 안에서 거릅니다. ORM을 쓰지 않은 까닭은 권한 조건이 SQL 안에
  들어가야 하기 때문입니다.

## 5. 명령 순서: CommandBlo

한 행을 바꾸는 명령은 언제나 같은 순서로 확인합니다. 이 순서를 BLO마다 쓰지 않고 `CommandBlo.locked` 한 곳에 둡니다.

```text
locked(session, 잠금 종류, 행 읽기, 권한 확인, 버전 꺼내기, 기대 버전)
  1. 잠금: ORGANIZATION(조직 잠금) | WORK(조직 작업 잠금) | NONE
  2. 행 잠그고 읽기    — 없으면 404
  3. 권한 확인          — 못 하면 403(또는 존재를 숨겨 404)
  4. 버전 비교          — 기대 버전과 다르면 409
  5. 행을 돌려줌 → BLO가 작업
```

- 9개 BLO의 18곳이 이것을 부릅니다(문서 회수·폐기, 폴더 이름 바꾸기, 정책 변경 신청·이동·결정, 긴급 열람, 부서 승계, 이슈 결정 3곳,
  지식 초안 고치기·자료 추가·빼기, 지식화 후보 승격·기각·재검토 완료, 지식 결재 상신·회수).
- 직접 버전을 비교하는 곳은 9곳 남았습니다. 7곳은 같은 요청 키로 한 번만 실행하는 `once` 안의 비교이고, 1곳은 행 읽기와 버전 비교
  사이에 다른 확인이 끼며(이슈 협업), 1곳은 권한 판정 결과를 감사 기록에 써야 합니다(지식 폐기).

## 6. 업무 예외와 HTTP 변환 한 곳

업무층(Service·BLO·DAO)은 HTTP를 모릅니다. `framework/exception`의 업무 예외를 던지고, HTTP 응답으로 바꾸는 것은 웹 층의
`GlobalExceptionHandler` 한 곳입니다.

| 업무 예외 | HTTP | 쓰는 때 |
|---|---|---|
| `BadRequestException` | 400 | 요청 값이 틀림 |
| `UnauthorizedException` | 401 | 세션 없음(`SESSION_REQUIRED`) |
| `ForbiddenException` | 403 | 업무 소속 없음·권한 없음 |
| `NotFoundException` | 404 | 없음, 또는 권한 밖 자원(있는지 드러내지 않음) |
| `ConflictException` | 409 | 버전이 바뀜·상태가 맞지 않음·조직 작업 중(`ORGANIZATION_BUSY`) |
| `TooLargeException` | 413 | 파일이 너무 큼 |
| `UnprocessableException` | 422 | 규칙에 맞지 않음(페이지 커서 등) |
| `TooManyRequestsException` / `RateLimitedException` | 429 | 질의 횟수 초과(`QUERY_RATE_LIMITED`, `Retry-After`) |
| `UnavailableException` | 503 | AI 서비스 등 바깥이 응답하지 않음 |

- 응답의 `code` 값은 `ErrorCode` 열거 하나에서만 나옵니다.
- 응답 JSON(문제 응답 형식)과 상태·머리글은 바꾸기 전과 같습니다. `GlobalExceptionHandlerTest`가 예전 방식과 새 방식의 응답을
  나란히 만들어 비교합니다.
- 구조 시험 `http-in-business`: service·blo·dao에서 `ResponseStatusException`·`HttpStatus` 같은 HTTP 타입을 쓰지 않습니다.

## 7. 예외 로그와 요청 추적 id

```mermaid
flowchart LR
  R["요청"] --> F["RequestIdFilter<br/>X-Request-Id 받거나 새로 만듦<br/>로그 문맥 request_id"]
  F --> C["Controller"] --> S["Service<br/>(로그 AOP)"]
  S -- "업무 예외" --> W["WARN 한 줄<br/>service·method·status·code·소요 시간<br/>스택 없음"]
  S -- "예상 밖 예외" --> E["ERROR + 스택 한 번<br/>예외 메시지는 남기지 않음"]
  S --> H["GlobalExceptionHandler<br/>HTTP 응답으로 바꿈"]
  H -- "Service를 거치지 않은 업무 예외만" --> W2["WARN 한 줄"]
  J["작업자·예약 작업"] --> FLOW["flow<br/>(같은 로그 AOP)"] --> S
```

- **한 예외는 한 번만** 기록합니다(`FailureLog`). Service가 다른 Service를 부르지 않지만, 작업자가 Service 둘을 이어 부르는 등
  같은 예외가 두 번 지나가도 처음 한 번만 남습니다.
- 예상 밖 예외는 **메시지를 지우고 클래스 이름과 스택만** 남깁니다. 예외 메시지에 사용자 자료가 섞여 나올 수 있기 때문입니다.
- 요청 추적 id는 요청마다 `X-Request-Id`(영문·숫자·`-` 64자 이내면 받은 값, 아니면 새 UUID)를 응답 머리글과 모든 로그 줄에
  붙입니다. 요청이 없는 작업자 호출은 Service 호출마다 새 id를 씁니다.
- 계정 id는 로그에 남기지 않습니다. 로그에 개인 식별값이 남지 않는지를 업무 흐름 시험이 확인합니다.
- 알려진 한계: HTTP로 들어온 요청의 예상 밖 500은 서블릿 컨테이너도 따로 기록할 수 있습니다.

## 8. DTO와 Converter

- Controller는 모델을 그대로 내보내지 않고, 자기 `controller` 패키지의 요청·응답 DTO(record)를 주고받습니다.
- 모델 ⇄ DTO 변환은 영역마다 하나인 Converter(예: `IssueConverter`)가 합니다. 목록·맵·`ResponseEntity` 안의 값만 바꾸는 도구는
  `framework/web/Convert`입니다.
- DTO의 JSON 모양은 모델과 같습니다. `ControllerDtoShapeTest`가 응답은 같은 JSON이 나오는지, 요청은 같은 JSON을 읽어 같은 모델이
  되는지 확인합니다.

## 9. 목록 한 쪽: framework/page

- 목록 API는 모두 `CursorPage<T>`(`{"items": [...], "nextCursor": "..."}`)로 답합니다. 마지막 쪽은 `nextCursor`가 null입니다.
- 요청 쪽은 `PageCursor`가 쪽 크기(1~100)와 커서를 읽고, 잘못된 값은 422입니다.
- 구조 시험 `page-type`: 페이지 타입은 `framework/page`에만 둡니다.

## 10. 세션

- 세션은 업무 DB가 아니라 **Redis**에 둡니다. 로그인할 때 조직·재직·발령(세션 문맥)을 세션 안에 같이 넣어 요청마다 DB를 거치지
  않습니다.
- 세션 문맥은 Service 입구에서 `CurrentSession`으로 꺼내 BLO에 인자로 넘깁니다. BLO는 세션을 직접 찾지 않습니다.
- 퇴사·비밀번호 초기화는 그 계정의 세션을 모든 서버에서 바로 끝내고, 발령·부서 변경은 표시만 해 두었다가 다음 요청에서 한 번만 DB로
  확인합니다.

## 11. 검색 질의: 짧은 트랜잭션 4단계

모델(임베딩·형태소·재정렬·생성)을 부르는 동안에는 DB 트랜잭션과 연결을 잡지 않습니다. 그래서 순서는 트랜잭션 없는
`DocumentQueryFlow`가 정하고, DB 단계 넷은 각각 `DocumentQueryService` 메서드 하나(짧은 트랜잭션)입니다. 모델은 flow가
`QueryModels`로 직접 부릅니다.

```mermaid
sequenceDiagram
  participant S as DocumentQueryFlow
  participant DB as DocumentQueryService(단계마다 트랜잭션)
  participant M as 모델(AI 서비스)
  S->>S: 질의 횟수 확인(Redis, DB 전)
  S->>DB: ① 시작: 질문 확인 · 조직 질의 잠금 · 세션 다시 읽기
  S->>M: 질문 이해(임베딩·형태소)
  S->>DB: ② 찾기: 권한 필터 안에서 키워드·벡터·그래프 후보
  S->>M: 재정렬
  S->>DB: ③ 고르기: 권한 다시 확인 · 문맥 고르기(판이 바뀌면 ② 한 번 더)
  S->>M: 답변 생성
  S->>DB: ④ 마무리: 권한 다시 확인 · 인용·링크 확인 · 기록
```

- 청크 본문이 Core 밖으로 나가기 직전(재정렬 전, 생성 전, 응답 전)마다 묻는 사람의 세션과 권한을 다시 확인합니다.
- `QueryTransactionsTest`가 실제 `DocumentQueryServiceImpl`에 트랜잭션 프록시를 씌워, 단계는 트랜잭션 안에서, 모델 호출은
  트랜잭션 밖에서 도는지 확인합니다.

## 12. 업무 패키지 사이 순환 금지

업무 영역(`com.ekl.common.*`, `com.ekl.core.*`)은 한 방향으로만 기댑니다. 아래 영역이 위 영역에 일을 맡겨야 할 때는 아래 영역이
인터페이스를 정하고 위 영역이 그것을 구현합니다.

| 끊은 순환 | 방식 |
|---|---|
| acl ↔ folder · document | acl이 `FolderPlacement`·`DocumentPlacement`(자원 옮기기)를 정하고 `FolderDao`·`DocumentDao`가 구현 |
| acl ↔ organization | acl이 `PrincipalDirectory`·`ClearanceDirectory`를 정하고 조직 DAO가 구현 |
| acl ↔ support | 권한으로 거른 쪽 결과 `AuthorizedPage`를 acl로 옮김 |
| issue ↔ knowledge | 종결 사례 `ClosedCase`를 issue로 옮기고, 지식 재사용 기록은 issue가 정한 `KnowledgeReuse`를 지식 DAO가 구현 |
| distribution ↔ knowledge | 쓰지 않는 참조 정리 |

구조 시험 `area-cycle`(ArchUnit slices): 업무 영역 사이에 순환이 없어야 합니다.

## 13. 구조 시험 목록

`core/src/test/java/com/ekl/architecture/`의 시험입니다. 남은 위반은 `known-violations.txt`에 적게 되어 있고 지금은 모두 0입니다.

| 시험(검사 이름) | 막는 것 |
|---|---|
| `LayerRulesTest` `blo-service` | BLO가 Service를 부름 |
| `service-service` | Service가 다른 Service를 부름 |
| `transaction` | Service가 아닌 곳에서 트랜잭션을 엶 |
| `short-transaction` | Service가 `TransactionTemplate`·트랜잭션 관리자를 직접 씀(선언적 트랜잭션만) |
| `business-inheritance` | service·blo 클래스가 framework Base 템플릿이 아닌 클래스를 상속 |
| `concrete-injection` | 업무 클래스가 빈 구현 클래스를 생성자로 받음 |
| `http-in-business` | service·blo·dao에서 HTTP 타입 사용 |
| `area-cycle` | 업무 영역 사이 순환 |
| `dao-base` / `dao-base-used` | Base 구조 밖의 DAO, Base를 안 쓰는 소유 DAO |
| `dao-row-type` | 소유 DAO의 행 타입이 자기 영역 최상위 record가 아님 |
| `nested-type` | 다른 객체 인터페이스 안의 중첩 타입 사용 |
| `page-type` | framework 밖의 페이지 타입 |
| `controller-dto` | Controller가 자기 DTO가 아닌 타입을 주고받음 |
| `DaoOwnershipTest` | 표마다 쓰는 DAO가 둘 이상, 조회 DAO의 쓰기, 이유 없는 손 쓰기 SQL |
| `ControllerDtoShapeTest` | DTO와 모델의 JSON 모양이 다름 |
| `TransactionBoundaryTest` | 기본 규칙과 같은 `@Transactional`을 다시 적음, Service 밖의 `@Transactional`, flow가 BLO·DAO·연결·트랜잭션에 닿음, Service·BLO·DAO가 flow를 부름, 인터페이스 없는 flow |

## 14. 기본 CRUD 템플릿: BaseService·BaseBlo

```text
framework/service   BaseService<T>        get(actor, id) · list(actor, 조건, 커서, 쪽 크기)
                    BaseCrudService<T>    + create · update · delete
                    BaseServiceImpl       세션을 꺼내 BLO에 맡김(코드 0줄로 get·list)
                    BaseCrudServiceImpl
framework/blo       BaseBlo<T>            get · list
                    BaseCrudBlo<T>        + create · update · delete
                    BaseBloImpl           권한 판정 → 판정으로 행 읽기 → 열람 감사 / 목록은 권한 조건 + 검색 + 쪽
                    BaseCrudBloImpl       업무 잠금 → 행 잠금 → 권한 → 버전 → 검사 → 쓰기
```

- 객체마다 Service 하나입니다(`DocumentService`·`IssueService`·`KnowledgeService`·`DistributionService`·`FolderService`).
  `BaseService`를 이어받아 기본 읽기는 코드 없이 얻고, 고유 기능만 메서드로 둡니다.
- 권한·감사·명령 순서는 framework 인터페이스(`ResourcePermissions`·`ReadAudit`·`CommandGuard`)로 부르고, common의
  `AuthorizationBlo`·`AuditBlo`·`CommandBlo`가 구현합니다(framework가 업무를 모르게).
- 이슈·지식·배포·문서·폴더는 `BaseCrudService`(기본 쓰기)를 열지 않습니다. 기본 쓰기는 결재·상태 전이·멱등 키를 건너뛰기 때문에,
  이 객체들의 쓰기는 고유 명령(결재 상신, 종결 등)으로만 합니다.
- 상세(`get`)도 목록(`list`)과 **같은 권한 조건 SQL**로 행을 읽습니다. 상세 전용 판정은 없습니다. 개별 판정
  (`AuthorizationBlo.check`, 문서 상세·긴급 열람 등이 씀)도 같은 규칙이라, 조회용 행(참조의 `resource_dependency_closure`,
  부모의 `resource_policy_paths`)이 아직 없으면 목록·상세·개별 판정 모두 닫힙니다. 시나리오 시험이 양방향(목록에 나오면
  상세가 열리고, 안 나오면 안 열림)과 조회용 행이 빠진 경우를 확인합니다. 열람 감사에는 개별 판정의 사람·정책 판도 남깁니다.

### 소유 DAO 표 30개 분류

| 분류 | 표 | 처리 |
|---|---|---|
| 객체 Service가 `BaseService` 받음(기본 get·list, 쓰기는 고유 명령) | `intake.documents`, `intake.document_folders`, `casework.issues`, `knowledge.knowledge_versions`, `distribution.distributions` | 템플릿 적용. 결재·상태 전이·멱등 키가 있어 `BaseCrudService` 쓰기는 열지 않음 |
| 추가만(`AppendOnlyDao`) | `audit.audit_events`, `ops.feedback` | 기록은 BLO가 남기고 API로 고치거나 지우지 않음 |
| 화면 읽기가 다른 표와 엮은 모양 | `iam.resource_policies`, `iam.acls`, `iam.emergency_access_grants`, `iam.no_reader_alerts`, `iam.policy_change_requests`, `iam.org_change_events`, `ops.assistant_runs`, `casework.issue_department_tasks`, `casework.knowledge_candidates`, `knowledge.approval_lines`, `ops.active_pipeline`, `eval.eval_sets`, `eval.eval_runs`, `intake.document_category_suggestions` | API가 돌려주는 모양(결재선·대상 이름·단계 등을 엮은 record)이 표 한 줄(T)과 달라 기본 get·list로 바꾸면 응답이 바뀜. 쓰기도 상태 전이(신청→승인·반려 등)라 고유 메서드 유지 |
| 내부 작업 표(API 조회 없음) | `intake.blobs`, `ops.idempotency_keys`, `iam.login_attempts`, `iam.principals`, `ops.outbox`, `knowledge.index_revisions`, `knowledge.graph_relations`, `intake.source_datasets`, `casework.ai_analyses` | BLO만 씀. 부르는 곳 없는 Service를 만들지 않음(안 쓰는 코드 정리 원칙) |

기본 넣기·고치기·지우기 SQL은 모든 소유 DAO가 이미 DAO Base(`TableWriter`)로 씁니다([4절](#4-dao-base-구조)).

## 15. 트랜잭션·로그 AOP: Service 인터페이스 경계

```mermaid
flowchart LR
  call["Service 인터페이스 메서드 호출"] --> log["로그 AOP<br/>(같은 경계 + flow)"]
  log --> q{"구현 메서드에<br/>@Transactional?"}
  q -- "있음(규칙과 다른 것)" --> std["스프링 표준 처리기<br/>그 표시대로"]
  q -- "없음" --> rule["기본 규칙 처리기<br/>get·list·find·count → 읽기 전용<br/>나머지 → 쓰기, 모든 예외에 되돌림"]
```

- 경계(`ServiceBoundary`)는 service 패키지의 클래스가 구현한 `*Service` 인터페이스의 메서드입니다. 스프링이 인터페이스로 주입하고
  프록시로 감싸는 그 자리에 트랜잭션과 로그를 겁니다.
- 기본 규칙은 `ServiceTransactionRule`입니다. 같은 `TransactionInterceptor`를 쓰고 속성만 규칙에서 나옵니다. 구현 메서드에
  `@Transactional`이 있으면 규칙 쪽은 손대지 않아 표준 처리기가 그 표시대로 하고, 한 메서드를 두 번 감싸지 않습니다.
- 규칙과 같은 표시 106개를 지웠습니다. 남은 표시는 규칙과 다른 것만입니다: 격리 수준(REPEATABLE_READ 조회, 질의·도우미
  READ_COMMITTED), 이름과 다른 읽기(`next`·`capabilities`·`current` 등 `readOnly = true`), 업무 예외에도 기록을 남기는
  `noRollbackFor`. 같은 표시를 다시 적으면 `TransactionBoundaryTest`가 실패합니다.
- 로그인 세션 메서드 5개(`current`·`selectAssignment`·`recheckDepartment`·`recheckAccounts`·`endSessions`)도 Service 규칙대로
  짧은 읽기 트랜잭션입니다(세션 쓰기는 Redis에만).

## 16. 트랜잭션 없는 흐름: flow 패키지

```mermaid
flowchart LR
  T["스케줄러·Controller"] --> F["flow<br/>트랜잭션 없음"]
  F -->|"① 일 받기"| S1["Service<br/>짧은 트랜잭션"]
  F -->|"② 모델 호출"| M["모델 포트<br/>(임베딩·재정렬·생성·분류)"]
  F -->|"③ 저장(모델 답 다시 검사)"| S2["Service<br/>짧은 트랜잭션"]
```

- 모델 답을 기다리는 동안(수 초~수십 초) DB 연결과 잠금을 잡지 않으려고, 그런 일은 `flow` 패키지에 둡니다. flow는 Service와
  모델 포트만 부르고, DB에는 Service로만 닿습니다. 모델 답을 믿지 않고 다시 검사하는 일은 저장 단계(Service → BLO)가 합니다.
- flow 목록: 그래프 추출·형태소 토큰·벡터 채우기(`core/job/flow`), 문서 성격 제안(`core/document/flow`), VOC 분석
  (`core/issue/flow`), 이슈 지식화 초안(`core/knowledge/flow`), 배포 발송(`core/distribution/flow`), 검색 질의·평가 실행
  (`core/retrieval/flow`), 도우미 실행(`core/assistant/flow`).
- 스케줄러는 시각만 정하고 flow를 부릅니다. Controller는 질의·도우미 실행·평가 실행만 flow로 받고 나머지는 Service로 받습니다.
- 배포 발송은 받는 사람마다 지금 트랜잭션의 savepoint를 씁니다(한 사람 실패가 다른 사람 발송을 되돌리지 않게).
- 남은 `TransactionTemplate`은 개발용 시연 데이터를 넣는 `DemoSeedRunner` 하나입니다(업무 계층 밖, 시작할 때 한 번).
