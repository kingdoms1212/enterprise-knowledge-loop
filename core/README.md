# EKL 업무 Core

Java 21 / Spring Boot 4로 만든 업무 서버입니다. 권한 판단, 업무 흐름(VOC 이슈 · 문서 · 지식 · 배포), 검색 실행, 감사 기록을
한 곳에서 맡습니다. AI 서비스와 DB는 Core가 계산해 넘긴 값만 쓰고 스스로 권한을 판단하지 않습니다.

## 관련 문서·주요 코드

- 전체 설명: [루트 README](../README.md) · [아키텍처](../README.md#architecture) · [권한 사전 필터 검색](../README.md#acl-aware-retrieval-권한-사전-필터-검색) · [연동 방식](../README.md#integration-연동-방식)
- 함께 동작하는 부분: [내부 AI 서비스](../ai/README.md) · [로컬 LLM 런타임](../llm/README.md) · [Web](../web/README.md)
- 계약·실행: [Core–AI OpenAPI 계약](../contracts/core-ai.openapi.json) · [실행 환경 구축 매뉴얼](../docs/setup/README.md) · [평가 묶음](../docs/eval/) · [업무 자동화 연결 자리](../automation/README.md)
- 권한 판정: [`AuthorizationBlo`](src/main/java/com/ekl/common/acl/blo/AuthorizationBlo.java)(인터페이스) · [`AuthorizationBloImpl`](src/main/java/com/ekl/common/acl/blo/AuthorizationBloImpl.java)(판정) · [`common/acl/`](src/main/java/com/ekl/common/acl/)
- 권한 사전 필터 검색: [`DocumentQueryServiceImpl`](src/main/java/com/ekl/core/retrieval/service/DocumentQueryServiceImpl.java)(짧은 트랜잭션 4단계) · [`DocumentQueryBloImpl`](src/main/java/com/ekl/core/retrieval/blo/DocumentQueryBloImpl.java) · [`DocumentQueryDaoImpl`](src/main/java/com/ekl/core/retrieval/dao/DocumentQueryDaoImpl.java) · [`RagTrace*`(검색 추적)](src/main/java/com/ekl/core/retrieval/)
- 구조 설계: [Core 설계 문서](../docs/core-architecture.md)(층·계층·Base·명령 순서·예외·로그·순환 금지·구조 시험·CRUD 템플릿·트랜잭션 AOP·flow) · [클래스 명세서](../docs/core-spec/README.md)(영역별 클래스·메서드 표, `scripts/core_spec.py`로 만듦)
- 공통 기반: [`framework/`](src/main/java/com/ekl/framework/) · 구조 시험 [`LayerRulesTest`](src/test/java/com/ekl/architecture/LayerRulesTest.java) · [`DaoOwnershipTest`](src/test/java/com/ekl/architecture/DaoOwnershipTest.java) · [`TransactionBoundaryTest`](src/test/java/com/ekl/architecture/TransactionBoundaryTest.java)
- 시험용 스키마: [`src/test/schema/`](src/test/schema/)

## 패키지 구조

```text
com.ekl
├─ framework/     업무와 상관없는 공통 기반
│  ├─ blo/           CommandResult(명령 결과)·CommandRules(버전 비교 등 명령 공통 규칙)
│  ├─ dao/           Base 구조: BaseDao<행>(표 하나의 주인), AppendOnlyDao(추가만: 감사·이력), QueryDao(조회 전용),
│  │                 Table·OwnsTables·TableCatalog(표 소유, 시작할 때 칸 목록 확인), TableWriter·Values(기본 쓰기),
│  │                 Query·Condition(목록 조회 객체, 조직·권한 조건은 항상 마지막에 붙음), QueryPage(쪽 번호 방식)
│  ├─ page/          CursorPage(목록 한 쪽 응답)·PageCursor(쪽 크기 1~100, 커서 만들기·읽기, 잘못되면 422)
│  ├─ session/       세션 문맥(SessionContext), Redis 세션 저장소, CurrentSession 인터페이스(Service 입구에서 꺼냄)
│  ├─ exception/     업무 예외(BadRequest·Unauthorized·Forbidden·NotFound·Conflict·TooLarge·Unprocessable·TooManyRequests·Unavailable)와 응답 code(ErrorCode)
│  ├─ web/           GlobalExceptionHandler(업무 예외 → HTTP 문제 응답, 한 곳), Convert(목록·맵·ResponseEntity 안의 값만 DTO로 바꿈)
│  ├─ db/ logging/   트랜잭션 설정, Service 호출 로그(AOP: 업무 예외 WARN 한 줄, 예상 밖 예외 ERROR+스택 한 번), 요청 추적 id(RequestIdFilter, X-Request-Id)
│  ├─ util/          Hashes(SHA-256)
│  └─ cluster/ ratelimit/ batch/   서버 여러 대 조율(한 대용·Redis), 질의 횟수 제한(Redis 토큰 버킷), 정해진 시각 작업(BatchRunner 인터페이스)
├─ common/        여러 업무가 함께 쓰는 기능
│  ├─ auth/          사번 로그인, 세션·업무 소속(발령) 선택, CSRF, 로그인 잠금
│  ├─ acl/           ACL·정책 템플릿·상속·객체 예외, 권한 판정, 검색 필터(ACL OID 집합), 정책 변경 승인, 긴급 열람,
│  │                 다른 영역에 맡기는 일의 인터페이스(FolderPlacement·DocumentPlacement·PrincipalDirectory·ClearanceDirectory)
│  ├─ document/      문서 등록·버전·게시·회수, 파싱 포트
│  ├─ folder/        폴더 생성·이동·보관, 권한 상속
│  ├─ organization/   조직·부서, 조직 승계
│  ├─ audit/         감사 기록(AuditDao, 추가만)
│  └─ support/       멱등 키, 조직 잠금(검색 게이트)·명령 실행(CommandBlo: 잠금 → 행 → 권한 → 버전 순서), 작업 대기열(OutboxDao), 원본 저장(BlobStore)
└─ core/          EKL 업무
   ├─ issue/         VOC 이슈: 반입·정제, AI 분류 제안과 확정, 담당·연결·협업, 종결
   ├─ knowledge/     지식 초안·결재·게시·개정, 지식화 후보, 재검토 기한
   ├─ distribution/  부서 배포, 배포 대상 미리보기, 전달 실패 재시도
   ├─ retrieval/     권한 사전 필터 하이브리드 검색, 지식그래프 확장, 재정렬, 답변 생성 연동(준비·생성·마무리), 검색 추적, 평가 관문
   ├─ feedback/      답변 피드백과 평가 질문 승격
   ├─ job/           outbox 작업자·스케줄러: 파싱, 색인, 벡터 후속 적재, 후보 색인, 지식그래프 추출
   ├─ assistant/     VOC 처리 도우미(단계 기록·제안·승인)
   ├─ ai/            AI 서비스 HTTP 클라이언트(HTTPS + HMAC 서명), 생성·임베딩·재정렬 포트
   ├─ document/      문서함 화면용 조회
   └─ demo/          개발용 시연 조직(EKL_DEMO_ENABLED=true일 때만)
```

각 업무 패키지는 `controller/ service/ blo/ dao/`와 모델(패키지 최상위 record)로 나뉩니다. 계층 규칙은 아래와 같고, 사람이 기억하는 대신 구조 시험(`architecture/`)이 막습니다. 이 계층 구조는 사용자가 입사 전부터 익숙했던 스프링 구조이고 이전 회사도 같은 방식입니다.

```
Controller ── 요청·응답 DTO(controller 패키지 record) ⇄ 영역별 Converter ⇄ 모델
   ↓            (스케줄러·질의·도우미·평가 실행은 ↓ flow: 트랜잭션 없이 Service 단계와 모델 호출 순서만)
Service  ── 트랜잭션·세션은 여기서만(인터페이스 경계 AOP). 다른 Service를 부르지 않고 여러 BLO를 조합
   ↓
BLO      ── 업무 규칙. 자기 DAO와 공통 BLO(CommandBlo 등)만 씀, Service는 부르지 않음, 트랜잭션을 열지 않음
   ↓
DAO      ── framework/dao Base 구조를 상속. 표 하나에 쓰는 DAO는 하나(소유 DAO), 여러 표를 엮는 화면 조회는 QueryDao
```

- Service·BLO·DAO는 인터페이스이고 `*Impl`이 구현합니다. 업무 클래스는 다른 빈을 인터페이스로 주입받아 조합하고, 상속은 framework의 Base(DAO Base, 기본 CRUD 템플릿 `BaseServiceImpl`·`BaseBloImpl` 등)에만 씁니다. 객체마다 Service 하나이고 `BaseService`에서 기본 get·list를 받습니다. 한 행을 바꾸는 명령의 확인 순서(조직 잠금 → 행 잠금·조회 → 권한 → 버전)는 `CommandBlo.locked` 한 곳에 있습니다. 세 계층 사이에 오가는 값은 모델 패키지 최상위 record이고, 다른 객체의 인터페이스 안에 넣은 중첩 타입은 쓰지 않습니다.
- 트랜잭션은 Service 인터페이스 경계에 AOP로 겁니다. 기본 규칙은 get·list·find·count로 시작하면 읽기 전용, 나머지는 쓰기, 체크 예외도 롤백이고, 규칙과 다른 것(격리 수준, 이름과 다른 읽기, noRollbackFor)만 구현 메서드에 `@Transactional`로 적습니다(같은 표시를 다시 적으면 구조 시험이 실패). 모델을 부르는 일(검색 질의·분류 제안·지식 초안·VOC 분석·배포 발송·도우미·평가·배경 작업)은 `flow` 패키지가 트랜잭션 없이 순서를 정하고, DB 단계는 Service 메서드 하나씩(짧은 트랜잭션)입니다. 예: 검색 질의는 시작 → 찾기 → 고르기(권한 재확인) → 마무리(권한 재확인) 4번의 트랜잭션이고, 임베딩·형태소·재정렬·생성 호출은 그 밖입니다.
- 세션은 Service 입구에서 `CurrentSession`으로 꺼내 BLO에 인자로 넘깁니다. BLO가 세션을 직접 찾지 않습니다.
- DAO는 Spring `JdbcClient`로 SQL을 직접 씁니다. 권한 조건이 SQL 안에 들어가야 해서 ORM을 쓰지 않았습니다. 기본 넣기·수정·삭제·충돌 무시·upsert는 Base(`TableWriter`)로 쓰고, Base로 말할 수 없는 SQL(다른 표와 엮는 수정, case, CTE, 계산 upsert 등)은 바로 위에 `// [고유 SQL] <이유>`를 적어야 합니다.
- 목록 한 쪽은 `framework/page`의 `CursorPage`로만 답합니다. Controller는 모델을 그대로 내보내지 않고 자기 패키지의 요청·응답 DTO를 주고받으며, 변환은 영역마다 하나인 Converter(예: `IssueConverter`)가 합니다. DTO의 JSON 모양은 모델과 같고 시험으로 확인합니다.
- 업무층은 HTTP를 모르고 `framework/exception`의 업무 예외를 던집니다. HTTP 응답(상태·`code`·머리글)으로 바꾸는 것은 `framework/web/GlobalExceptionHandler` 한 곳입니다.
- Service·flow 호출 로그는(트랜잭션과 같은 인터페이스 경계) 메서드·성공 여부·소요 시간·예외 타입만 남기고 인자와 반환값은 남기지 않습니다. 업무 예외는 WARN 한 줄(상태·`code`, 스택 없음), 예상 밖 예외는 ERROR와 스택 한 번(예외 메시지 없이 클래스 이름만)이고, 한 예외는 한 번만 남습니다. 모든 로그 줄에 요청 추적 id(`X-Request-Id`)가 붙습니다.
- 업무 영역 사이에는 순환이 없습니다. 아래 영역이 위 영역에 맡길 일은 아래 영역이 인터페이스를 정하고 위 영역 DAO가 구현합니다.
- 비동기 작업은 `Scheduler`(파싱은 `DocumentParseWorker`) → flow → 단계별 Service 트랜잭션 → BLO → DAO 순서입니다. 파싱·임베딩처럼 AI 서비스를 부르는 동안에는 트랜잭션과 DB 연결을 잡지 않도록, 작업 가져오기·결과 기록을 각각 짧은 트랜잭션으로 나눴습니다.

## API 개요

모든 경로는 `/api/v1`로 시작합니다. 로그인과 CSRF 조회를 뺀 모든 요청에 세션 쿠키와 업무 소속(발령) 선택이 필요하고,
쓰기 요청에는 CSRF 헤더, 생성·게시·배포 요청에는 `Idempotency-Key` 헤더가 필요합니다. 모든 핸들러는 접근 규칙을
선언해야 하며, 시험이 선언 없는 핸들러를 찾아냅니다.

| 영역 | 주요 경로 |
|---|---|
| 인증·세션 | `POST /sessions`, `PUT /sessions/current/assignment`, `GET /me`, `GET /authentication/csrf` |
| 문서·폴더 | `/documents`, `/document-folders`, `POST /documents/policy-preview` |
| VOC 이슈 | `/issues` (반입·분류 확정·담당·연결·협업·종결), `/department-tasks` |
| VOC 처리 도우미 | `POST·GET /issues/{id}/assistant-runs`, `POST /assistant-proposals/{id}/approve`·`/reject` (설정으로 켤 때만) |
| 지식·배포 | `/knowledge` (초안·상신·결재·개정), `/distributions` (배포·지식함·재전달) |
| 검색·질의 | `POST /rag/queries`, 답변 피드백, 검색 추적(`/rag-requests`) |
| 운영 | 파이프라인·평가 관문(`/pipelines`, `/eval-sets`), 분류 프롬프트 활성화·롤백(`/triage-prompts/{id}/activate`), 작업 재처리, 정책 변경 승인, 긴급 열람, 볼 수 있는 사람이 없는 자료, 조직 승계 |

VOC 분류 제안(R05·R41): 반입 작업이 정제·규칙 결과까지 한 트랜잭션에서 하고, 조직에 활성화된 분류 프롬프트가 있으면 트랜잭션·DB 연결 없이 AI 서비스 `/internal/triage`를 부른 뒤 두 번째 트랜잭션에서 제안을 `casework.ai_analyses`(추가만 됨)에 남깁니다. 부서 후보는 조직의 부서 목록, 참고 자료 후보는 조직 전체가 열 수 있는 게시 지식만 보내고, 화면은 읽는 사람이 지금 열 수 있는 자료만 보여 줍니다. 재시도할 수 있는 실패는 세 번까지 다시 하고, 그래도 실패하면 실패 기록과 함께 규칙 결과(`RULE_FALLBACK`, 수동 확인)로 채우고 이슈는 `ANALYSIS_FAILED`가 됩니다. 사람 확정값은 `casework.issues`의 `*_final`에 따로 둡니다. 분류 프롬프트는 그 프롬프트로 잰 HOLDOUT `CLASSIFY` 평가 PASS(유형 정확도 0.8 이상이면서 키워드 규칙 이상, 메인 부서 정확도 0.7 이상)가 있어야 켤 수 있고(R51), 켠 적이 없으면 키워드 규칙만 씁니다. 부서마다 하는 일(`iam.departments.duty`, 300자 이내)을 적어 두면(`PUT /api/v1/triage-departments/{id}/duty`, 파이프라인 관리 권한) 부서 후보와 함께 모델에 보냅니다(프롬프트 `voc-triage-v3`). 로컬 개발 환경에는 v3을 켜 두었습니다(2026-12-28, 시연 조직 부서 4개에 해당하는 보류 세트 10건으로 잰 Core 관문 PASS: 유형 0.9, 메인 부서 0.7). 알려진 한계: 오프라인 보류 세트 20건(부서 8개)에서 유형 정확도가 v2 0.95 → v3 0.85로 내려갔고, 메인 부서 오답 5건 중 4건이 고객지원팀으로 쏠렸습니다(`ai/README.md`). `/triage-prompts/{id}/rollback`은 전에 켠 적이 있는 프롬프트로만 돌아갑니다. 모델을 끄고 키워드 규칙만 쓰려면 `POST /api/v1/triage-rules/activate`(파이프라인 관리 권한, 사유 필수, 중복 요청 키, 본문 `{"reason", "expected_active_prompt"}`)를 부릅니다. 더 보수적인 쪽이라 관문이 없고, 켜기·되돌리기와 같은 이력(`kind` `RULES`, V40)과 감사 기록(`TRIAGE_METHOD_CHANGE`)에 남습니다. 그 뒤 전에 켰던 프롬프트로는 rollback으로 돌아갈 수 있습니다.

VOC 처리 도우미(R60·S076): 담당자가 이슈 화면에서 실행하면 Core가 작은 상태 기계로 최대 6단계를 돕니다. 단계마다 ① 짧은 트랜잭션에서 세션 문맥·조직 권한 판 번호가 그대로인지 확인 ② 트랜잭션 없이 AI 서비스 `/internal/agent-step`에 다음 행동을 묻고 ③ 도구(검색·비슷한 VOC·지난 VOC 열기)를 **실행한 담당자 본인 권한**으로 기존 서비스에 맡겨 실행(각자 짧은 트랜잭션) ④ 단계 기록을 추가만 합니다(`ops.assistant_steps`, V41). 모델에는 권한 필터를 거친 결과만 `s1`·`i1` 같은 키로 보냅니다. 세션·권한이 바뀌거나, 같은 요청을 반복하거나, 근거 키를 지어내거나, 시간이 넘으면 멈춥니다. 최종 결과는 제안(`ops.assistant_proposals`, 전·후 값과 이슈 버전)으로만 저장하고, 실행한 사람이 승인하면 그 사람 권한으로 기존 분류 확정·결정·지식화 요청 API가 돌며, 그 사이 이슈가 바뀌었으면 `STALE`(409)로 끝납니다. 실행·승인·거절은 감사 기록에 남습니다. 기본은 꺼짐이고 `EKL_ASSISTANT_ENABLED=true`(로컬 스택은 켬)로 켭니다. 꺼져 있으면 실행 요청은 404, 조회는 `enabled: false`입니다. 위험 검토는 비공개 `review/agent/`에 있습니다.

질의 횟수 제한과 답변 속 링크(S074): 문서 질의(`POST /api/v1/rag/queries`)는 DB·모델에 닿기 전에 계정마다 Redis 토큰 버킷(`ekl:rate:query:{계정}`, 서버 여러 대가 같은 버킷을 셈)에서 한 개를 꺼냅니다. 비었으면 429 `QUERY_RATE_LIMITED`와 `Retry-After`(초)를 돌려주고 요청 기록도 남기지 않습니다. 한도는 `ekl.query-limit.capacity`(기본 20)와 `refill-per-minute`(기본 20), 끄기는 `ekl.query-limit.enabled=false`입니다. Redis에 닿지 못하면 막지 않고 통과시키며 경고 로그만 남깁니다(한도는 모델 보호용이지 권한 규칙이 아님). 답변에 남은 EKL 내부 상세 링크(문서·지식)는 응답 직전, 출처 권한을 다시 확인하는 같은 잠금 안에서 묻는 사람의 읽기 권한(긴급 열람 제외)으로 하나씩 확인해 못 읽는 것은 링크를 빼고 글자만 남깁니다. 그 밖의 링크·이미지·HTML은 지금처럼 답변 전체를 막습니다(`OutputGuard`).

지식 초안 AI 원안(R09·T144): 지식으로 남기기를 켠 채 종결하면 초안 작업이 ① 짧은 트랜잭션에서 작업을 맡고(임대 120초) ② 다른 트랜잭션에서 이슈를 확인해 자료(정제된 VOC, 현재 결정과 사유, 처리 결과·적용 조건·한계)를 읽은 뒤 ③ 트랜잭션·DB 연결 없이 AI 서비스 `/internal/knowledge-draft`를 부르고 ④ 세 번째 트랜잭션에서 이슈를 다시 잠가 확인한 뒤 AI 원안을 `casework.ai_analyses`(task `KNOWLEDGE_DRAFT`, 추가만 됨)에 남기고 그것으로 초안 버전을 만듭니다. 초안이 어느 AI 결과에서 나왔는지는 `knowledge.issue_draft_origins`(`drafted_by`, `ai_analysis_id`, V39)에 남고, 사람이 고치는 것은 초안 버전 본문뿐이라 원안은 그대로 남습니다(화면의 "AI 원안"). 모델을 기다리는 동안 이슈 기록이 바뀌면 새 기록으로 다시 만들고, 그 사이 사람이 초안을 만들었으면 그 초안을 씁니다. 재시도할 수 있는 실패는 세 번까지 다시 하고, 그래도 실패하면 실패 기록과 함께 이슈 기록 틀 초안(`TEMPLATE`)을 만들어 사람이 씁니다. 처리 없이 종결했고 적용 조건이 없으면 모델이 무엇을 썼든 적용 조건은 자리 표시로 남아 사람이 채워야 올릴 수 있습니다. AI 원안은 `ekl.knowledge-draft.prompt`(예: `knowledge-draft-v1`)를 설정했을 때만 만들고, 비워 두면 예전처럼 틀 초안만 만듭니다.

오류 응답은 `{"code": …}` 형식이고, 업무 예외를 웹 층 `GlobalExceptionHandler`가 문제 응답(JSON)으로 바꿉니다. 세션이 없으면 `401 SESSION_REQUIRED`, 업무 소속이 없으면 `403 ASSIGNMENT_REQUIRED`,
권한 밖 자원은 존재 여부를 드러내지 않도록 `404`입니다. 질의 결과 상태(`NO_EVIDENCE`, `ACL_CHANGED`, `TIMEOUT` 등)는
[루트 README의 예외 처리 설계](../README.md#exception-handling-예외-처리-설계)를 따릅니다.

## DB 마이그레이션

Flyway로 적용합니다. 마이그레이션 V1~V42는 저장소 루트 `db/migration/`에 있고(비공개, 공개 저장소에 없음), 빌드가 이것을 JAR에 넣습니다. 공개 저장소의 시험은 그 결과를 한 파일로 만든 시험용 스키마(`src/test/schema/`)를 씁니다. Flyway는 스키마 소유자(`ekl_owner`)로, 애플리케이션은 쓰기 권한만 있는 `ekl_app`으로 접속합니다.

## 실행

전체 구성 실행은 [실행 환경 구축 매뉴얼](../docs/setup/README.md)을 따릅니다. Core만 띄울 때는 DB를 먼저 올린 뒤:

```sh
cd core
./gradlew bootRun          # Windows: .\gradlew.bat bootRun
```

| 환경 변수 | 뜻 |
|---|---|
| `EKL_DB_URL`, `EKL_DB_OWNER_PASSWORD`, `EKL_DB_APP_PASSWORD` | DB 주소와 계정 비밀번호 |
| `EKL_BLOB_ROOT` | 원본 파일·VOC 원문 보관 경로 (기본 `var/blobs`) |
| `EKL_AI_ENABLED`, `EKL_AI_BASE_URL`, `EKL_AI_SIGNING_KEY`, `EKL_AI_CA_FILE` | AI 서비스 연결 (HTTPS, HMAC 서명 키, CA) |
| `EKL_DEMO_ENABLED`, `EKL_DEMO_PASSWORD` | 개발용 시연 조직 생성 (운영에서는 끔) |
| `EKL_REDIS_HOST`, `EKL_REDIS_PORT`, `EKL_REDIS_USERNAME`, `EKL_REDIS_PASSWORD`, `EKL_REDIS_SSL` | 세션 저장소 Redis (기본 `127.0.0.1:6379`, 사용자 `ekl_core`, TLS 켬. 주소 한 줄(URL) 방식은 사용자·비밀번호 설정을 덮어써서 쓰지 않음). CA는 `SPRING_SSL_BUNDLE_PEM_REDIS_TRUSTSTORE_CERTIFICATE`·`SPRING_DATA_REDIS_SSL_BUNDLE=redis` |
| `EKL_SESSION_RECHECK` | 기본 비어 있음(주기 확인 없음). 시험처럼 DB를 직접 고치는 경우에만 `0s`(요청마다). 아래 |
| `EKL_CLUSTER_*` | 서버 여러 대 조율(잠금·생성 칸·처리 중 표시). 기본 꺼짐, 켜면 Redis로 서버끼리 공유. 목록은 아래 |

### 세션 (2026-12-20, Redis)

세션은 DB가 아니라 Redis에 둡니다(Spring Session Data Redis, 계정별로 세션을 찾을 수 있는 indexed 방식). 로그인할 때 조직·재직·발령(세션 문맥)을 세션 안에 같이 넣어서, 요청마다 DB를 거치지 않습니다. 주기적으로 DB에 다시 묻지 않고, 바뀐 쪽에서 알려 줍니다: 퇴사·비활성·비밀번호 초기화는 `LoginService.endSessions`로 그 계정의 세션을 모든 서버에서 바로 끝내고, 발령·부서 변경(하루 한 번 인사 연동, Core의 부서 폐지)은 `recheckAccounts`·`recheckDepartment`로 표시해 다음 요청에서 한 번만 DB로 확인합니다. 예전 세션 표(`iam.http_sessions`, `iam.session_contexts`)는 V36에서 지웠습니다.

### 서버 여러 대(N중화) 설정 (2026-12-20, 자리만)

`framework/cluster/`에 서버끼리 같이 써야 하는 기능 네 가지의 인터페이스가 있습니다: 이름 잠금(`ClusterLocks`), 서버 전체 기준 칸 세기(`ClusterPermits`, 예: 생성 동시 1·대기 8), 짧은 "처리 중" 표시(`ClusterMarks`), 모든 서버에 보내는 알림(`ClusterEvents`). 구현은 한 프로세스 안의 `LocalCluster`(기본)와 Redis의 `RedisCluster`(`EKL_CLUSTER_ENABLED=true`, `EKL_CLUSTER_PROVIDER=redis`) 두 가지입니다. Redis는 세션과 같은 `spring.data.redis` 연결을 쓰고, 키는 Core 사용자가 쓸 수 있는 `ekl:cluster:` 아래에 둡니다. 잠금과 칸에는 임대 기한이 있어 주인 서버가 죽어도 그 시간이 지나면 풀립니다. 켜면 쓰이는 곳은 세 곳입니다. ① 답변 생성과 그래프 추출이 AI 서비스를 부르기 전에 서버 전체 생성 칸을 받습니다(꺼져 있으면 AI 서비스 자체 칸만 씀). ② 정해진 시각 작업(`BatchRunner`)은 이름 잠금을 잡은 한 대만 돕니다. ③ 임베딩·형태소·그래프 작업자는 집은 개정에 처리 중 표시를 남기고, 실패한 개정은 쉬는 시간 동안 모든 서버가 건너뜁니다(`RevisionClaims`, 이 표시는 켜지 않아도 한 대 안에서 같은 방식으로 동작).

| 환경 변수 | 기본값 | 뜻 |
|---|---|---|
| `EKL_CLUSTER_ENABLED` | `false` | 끄면 아래 값과 무관하게 한 대 동작 |
| `EKL_CLUSTER_PROVIDER` | `local` | `local` \| `redis` |
| `EKL_CLUSTER_NODE_ID` | (호스트+프로세스) | 서버 이름 |
| `EKL_CLUSTER_LOCK_LEASE` | `300s` | 잠금 주인이 죽었을 때 풀리는 시간 |
| `EKL_CLUSTER_GENERATION_PERMITS` / `_QUEUE` / `_MAX_WAIT` / `_LEASE` | `1` / `8` / `30s` / `300s` | 서버 전체 생성 칸 |
| `EKL_CLUSTER_QUERY_DEDUP` | `0s` | 같은 사람·같은 질문 연타 막기. `0s`는 끔 |

검토 내용(무엇을 Redis에, 무엇을 DB에 두는지)은 비공개 검토 문서에 있습니다.

### 개발용 시연 조직

`EKL_DEMO_ENABLED=true`로 시작하면 가상 조직(`90000000-0000-0000-0000-000000000001`)이 한 번 만들어집니다.
모든 계정의 비밀번호는 `EKL_DEMO_PASSWORD`입니다.

| 사번 | 이름 | 부서 | 역할 |
|---|---|---|---|
| 00101 | 김지원 | 고객지원팀 | VOC 이슈·문서·지식 작성 |
| 00102 | 박서준 | 개발팀 | 작성 + 합의·승인 |
| 00103 | 이하늘 | 고객지원팀 | 지식 최종 승인 |
| 00104 | 최운영 | 운영팀 | 작성 + 승인 + 운영 관리(정책·조직·파이프라인·재처리) |
| 00105 | 정영업 | 영업팀 | 작성 (권한 차이 시연용) |

## 시험

`./gradlew test` (Docker 필요, 시험 114개, 약 4~7분). 비공개 `db/`가 없으면 시험용 스키마로 돕니다(`-PtestSchema`로 강제). Testcontainers가 PostgreSQL 16 + pgvector를 한 번 띄우고 모든 시험 클래스가 같은 DB와 Spring 컨텍스트를 씁니다.

| 시험 | 확인하는 것 |
|---|---|
| `it/PlatformRulesTest` | 마이그레이션과 DB 역할 분리, SQL 점검 스크립트, 모든 API의 접근 규칙 선언, 기본 차단, 서비스 계층 트랜잭션 |
| `it/BusinessFlowScenarioTest` | 로그인부터 문서·VOC 이슈·검색 질의·지식 결재·배포까지 실제 HTTP API로 이어서 실행하고, 그 결과 데이터 전체에서 개별 권한 판정·일괄 판정·검색 필터가 같은 답을 내는지 대조 |
| `it/*Steps` | 위 시나리오의 영역별 단계 (접근·이슈·검색·지식) |
| `retrieval/SearchFilterEquivalenceTest` | 무작위 조직에서 검색 필터(SQL)와 자원별 판정이 같은지 |
| `retrieval/KeywordQueryTest`, `ai/InternalAiClientTest`, `issue/blo/IssueSimilarityTest` | 한국어 키워드 질의 변환, AI 서비스 계약·서명, 유사 이슈 후보 |
| `DemoSeedTest` | 시연 조직 생성 |
| `architecture/LayerRulesTest` | 계층 규칙(ArchUnit): BLO는 Service를 부르지 않음, 트랜잭션은 Service에서만, Service끼리 부르지 않음, 짧은 트랜잭션 Service에 `@Transactional` 없음, 모든 DAO는 Base 구조, 소유 DAO는 Base를 씀, 다른 객체 인터페이스의 중첩 타입 금지, 페이지 타입은 framework만, Controller는 자기 DTO만, 업무층에 HTTP 타입 없음, service·blo 상속 없음, 구현 클래스 직접 주입 없음, 업무 영역 사이 순환 없음. 남은 위반은 `known-violations.txt`(지금 0) |
| `architecture/DaoOwnershipTest` | 표마다 쓰는 DAO가 하나인지, 조회 DAO가 쓰지 않는지, 손 쓰기 SQL마다 `[고유 SQL]` 이유가 있는지 |
| `architecture/ControllerDtoShapeTest` | Controller DTO 153쌍: 응답은 모델과 DTO의 JSON이 같은지, 요청은 같은 JSON을 읽어 같은 모델이 되는지 |
| `retrieval/service/QueryTransactionsTest`, `retrieval/blo/QueryPhasesTest` | 모델 호출 동안 DB 트랜잭션이 없는지, 질의 단계 순서·권한 재확인 |
| `framework/dao/TableWriterTest`, `framework/page/PageCursorTest` | Base 쓰기 SQL과 칸 검사, 커서·쪽 크기 |
| `framework/web/GlobalExceptionHandlerTest`, `framework/logging/FailureLoggingTest` | 업무 예외의 HTTP 응답이 예전과 같은지(상태·JSON·머리글), 업무 예외 WARN 한 줄·예상 밖 예외 ERROR 스택 한 번·한 예외 한 번·요청 추적 id |
| `SessionContextCacheTest`, `RedisClusterTest`, `RedisRateLimiterTest`, `LocalClusterTest`, `BatchJobsTest`, `RevisionClaimsTest` | 세션 문맥 캐시와 무효화, 서버 여러 대 조율, 질의 횟수 제한, 정해진 시각 작업, 처리 중 표시 |
