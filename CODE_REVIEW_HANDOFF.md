# Enterprise Knowledge Loop 코드 리뷰 인계서

**기준** `main`의 `68fac18` 및 로컬 작업 트리 · 2026-11-29
**범위** Core, Web, AI, PostgreSQL 마이그레이션 및 시험
**목적** 구현된 업무 흐름의 정확성과 권한 경계를 점검하고, 다음 기능을 붙이기 전에 고칠 결함을 정한다.

## 1. 시스템 구성

EKL은 사내 문서를 권한 범위 안에서 검색하고, VOC 처리 경험을 사람이 검증한 지식으로 만들어 부서에 공유하는 단일 저장소 프로젝트다. Core가 업무 상태·권한·감사·작업 큐를 관리한다. 브라우저는 Core의 `/api/v1`을 호출하고, Core는 내부 AI의 파싱·생성 인터페이스를 사용한다.

```mermaid
flowchart LR
    U[React Web] -->|세션 쿠키·CSRF| C[Java Spring Boot Core]
    C --> D[(PostgreSQL 16 / pgvector)]
    C --> F[(로컬 원본 파일 저장소)]
    D -->|outbox| W[Core 작업자]
    W -->|문서 파싱| A[Python FastAPI]
    W --> V[VOC 마스킹·더미 분류]
    V -->|정제 결과·분류 제안| D
    C -->|검색 근거 제공| A
    A --> P[PDF·DOCX·TXT 텍스트 추출]
    A --> G[더미 생성 DUMMY]
```

| 파트 | 현재 구조 | 시작점 |
| --- | --- | --- |
| Core | Java 21, Spring Boot, Gradle Wrapper 8.14.3, Kotlin DSL, Version Catalog. `ekl-core` 소스셋 아래 `com.ekl.framework`는 공통 JDBC·트랜잭션·로그, `com.ekl.common`은 인증·ACL·문서·폴더, `com.ekl.core`는 VOC·Case·지식·배포·AI 연동을 맡는다. 업무 호출은 Controller → Service → BLO → DAO와 인터페이스·구현체 구조를 쓴다. | [Gradle](core/build.gradle.kts) · [Version Catalog](core/gradle/libs.versions.toml) · [Core README](core/README.md) |
| Web | React 19·TypeScript·Vite, React Router, TanStack Query, Zustand 작업 탭, CSS Modules. 세션과 현재 발령별 API 응답을 화면에 연결한다. | [라우터](web/src/app/router/AppRouter.tsx) · [메뉴와 작업 탭](web/src/app/layout/AppLayout.tsx) · [패키지 정의](web/package.json) |
| AI | Python 3.12·FastAPI. `/internal/parse`와 `/internal/generate`를 제공한다. 파싱은 실제 파일을 읽고, 생성은 `DUMMY` 계약으로 동작한다. | [FastAPI](ai/app/main.py) · [Core–AI OpenAPI](contracts/core-ai.openapi.json) |
| DB·로컬 환경 | Flyway V1~V27. V1~V21과 SQL 스모크 시험은 로컬 `db/`에 있고, V22 파싱 결과·V23 문서 지식 결재·V24 VOC 정제 제목·V25 VOC 분류 확정·V26 운영 승계 및 파이프라인 역할·V27 Case 초안 연결은 Core 리소스에 있다. Compose는 DB를 실행하며 Core·Web·AI는 개별 프로세스로 기동한다. | [DB Compose](infra/compose.core.yaml) · [Core 설정](core/src/main/resources/application.yml) · [추가 마이그레이션](core/src/main/resources/db/migration) |

## 2. 기능별 구현과 남은 경계

| 기능 | 현재 구현 | 남은 작업·검증 | 코드 시작점 |
| --- | --- | --- | --- |
| 서버 공통 | Spring JDBC, Service 트랜잭션 AOP와 롤백, Log4j2 Service 호출 로깅, 감사 기록, outbox, 멱등 키·기대 버전 처리. | 권한 선언 누락을 찾는 아키텍처 시험과 운영 가시성. | [프레임워크](core/src/main/java/com/ekl/framework) · [공통 명령](core/src/main/java/com/ekl/common/support) |
| 인증·업무 소속 | 사번 로그인, bcrypt, Spring Session JDBC, Secure·HttpOnly 쿠키, CSRF, 본직·겸직 선택·전환, 로그아웃. 업무 API의 세션 필터가 유효한 계정·재직·발령을 확인한다. Web은 세션을 다시 조회하며 이전 소속의 조회 캐시와 작업 탭을 정리한다. | 발령 변경과 진행 중 요청이 겹칠 때 권한·응답 일관성 검토. | [보안 체인](core/src/main/java/com/ekl/common/auth/CoreSecurity.java) · [세션 필터](core/src/main/java/com/ekl/common/auth/filter/SessionContextFilter.java) · [Web 세션](web/src/features/session/model/session.ts) |
| 접근 제어 | 현재 발령의 역할·보안 등급·업무 범위와 ACL, 정책 템플릿·폴더 상속·출처 의존성을 대조한다. 단건과 목록에 서버 권한을 적용한다. 검색은 READ·SEARCH가 허용된 자원과 정책 revision으로 후보를 제한한다. 폴더·문서 규칙 미리보기, 정책 축소 반영, 독립 확대 승인과 하위 ACL·색인 일관성까지 연결한다. | 교차 부서 정책 이관과 긴급 열람 관리 흐름. | [권한 판단](core/src/main/java/com/ekl/common/acl/blo/AuthorizationBloImpl.java) · [정책 등록](core/src/main/java/com/ekl/common/acl/blo/PolicyRegistrationBloImpl.java) · [권한 목록 조회](core/src/main/java/com/ekl/common/support/AuthorizedPage.java) |
| 문서·폴더 | 권한이 적용되는 문서함, 폴더 생성·이름 변경·빈 폴더 보관, 업로드 정책 미리보기, PDF·DOCX·UTF-8 TXT 등록·버전 추가·게시·회수·폐기. 게시 대상은 파싱 완료 버전이다. 같은 부서 문서·폴더 이동과 권한 변경 패널을 제공한다. | 다른 부서로 이동할 때의 소유권 이관 승인. | [문서 명령](core/src/main/java/com/ekl/common/document/blo/DocumentCommandBloImpl.java) · [폴더 명령](core/src/main/java/com/ekl/common/folder/blo/FolderCommandBloImpl.java) · [Web 문서함](web/src/pages/document-library/DocumentLibraryPage.tsx) |
| 문서 파싱·색인 | Core가 저장한 원본을 내부 AI로 보내 페이지·문단 위치를 추출한다. 텍스트 없는 PDF는 `OCR_REQUIRED`로 분류한다. 게시 이벤트로 문서 청크를 PostgreSQL 키워드 색인에 저장한다. 게시 회수·버전 교체 시 기존 색인의 검색 자격을 정리한다. 게시 지식도 청킹하고 활성 색인을 갱신한다. 파이프라인에서 개발용 임베딩을 지정하면 pgvector 적재까지 수행한다. | 운영 임베딩 모델·한국어 형태소 분석기·스캔 문서 OCR. | [파싱·색인 작업자](core/src/main/java/com/ekl/core/job) · [파서](ai/app/parsing.py) |
| 문서·지식 질의 | 게시 문서와 지식의 ACL 사전 필터를 공유하는 PostgreSQL FTS·pgvector 쿼리, RRF, 규칙 기반 재정렬, 벡터 미준비 시 FTS fallback. 생성 전후에 현재 발령·출처·정책을 다시 확인하고 정확한 버전을 표시한다. 생성 모드는 `DUMMY`다. | 실제 로컬 임베딩·Reranker, 모델 비교와 답변 보안 실측, 이전 답변 권한 재확인. | [질의 처리](core/src/main/java/com/ekl/core/retrieval/blo/DocumentQueryBloImpl.java) · [검색 SQL](core/src/main/java/com/ekl/core/retrieval/dao/DocumentQueryDaoImpl.java) · [Web 질의](web/src/pages/document-query/DocumentQueryPage.tsx) |
| VOC 접수·정제·분류 | 수동·UTF-8 CSV 접수, 중복 행 제외, 원문 분리, 정제 제목·본문의 패턴 마스킹과 실패 격리. `READ_RAW` 별도 확인과 감사 후 원문을 제공한다. 정제에 성공한 건에 규칙 기반 더미 분류를 붙이고, 사람이 확정해 새 Case를 만들거나 같은 업무 부서의 기존 Case에 연결한다. 확정 유형·긴급도·이유·행위자를 VOC에 기록한다. | 운영 표본의 정제 품질 검증, 검토 필요 격리 건의 처리·재분석, VOC 분류 단계에서 협업 요청 동시 생성. 기존 데이터에서 안전한 정제 제목이 없으면 제목은 비워 두고 Case 생성에는 기본값을 사용한다. | [Worker](core/src/main/java/com/ekl/core/voice/blo/VoiceIntakeJobBloImpl.java) · [VOC 명령](core/src/main/java/com/ekl/core/voice/blo/VoiceCommandBloImpl.java) · [Web 수신함](web/src/pages/voice-intake/VoiceIntakePage.tsx) |
| Case 처리·협업 | 메인 부서의 담당자 변경, 사람 결정·종결, 관련 부서 업무 요청, 수락·시작·완료·반송·재요청·취소 및 상태 이력. 협업 범위 내 의견·조치·참고 자료를 기록하고 참고 자료의 현재 READ를 매번 확인한다. 필수 업무가 남은 Case는 종결을 막는다. | 메인 부서 이관과 ACL 승인 연동, 의견 개정, 조치 결과 전이, Case 전체 참고자료 목록. | [Case 명령](core/src/main/java/com/ekl/core/casework/blo/CaseCommandBloImpl.java) · [협업 명령](core/src/main/java/com/ekl/core/casework/blo/CaseCollaborationBloImpl.java) · [Web 협업](web/src/features/casework/components/CaseTaskPanels.tsx) |
| 문서 기반 지식 | 게시 문서를 근거로 초안 생성·수정, 작성자 목록·버전 상세·결재 대기 목록, 상신, 독립 최종 승인, 보완 요청·반려, 폐기. 작성자와 승인자는 다른 사람이어야 한다. 최종 승인에서 본문·ACL·정책·근거·배포 대상 해시를 다시 비교한다. | 처리 Case의 결과 검증과 초안 생성, 관련 부서 병렬 합의, 결재선 조정, 공유 범위 확대 승인·추가 대상 선택. | [지식 조회](core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeWorkspaceBloImpl.java) · [결재 BLO](core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeReviewBloImpl.java) · [결재 DAO](core/src/main/java/com/ekl/core/knowledge/dao/KnowledgeReviewDaoImpl.java) · [Web 결재](web/src/pages/knowledge-workspace/KnowledgeWorkspacePage.tsx) |
| 배포·부서 지식함 | 최종 승인과 게시·소유 부서 배포 예약을 같은 트랜잭션에 저장한다. 자동 전달 작업자는 현재 정책과 일치하는 키워드·벡터 색인이 준비된 지식에 대해 수신 발령·READ를 확인한다. 부서 지식함, 열람 확인, 다음 Case에서 해당 게시 버전 선택을 연결했다. 같은 작업자가 수동 배포와 실패한 수신자 재전달에도 현재 열람 권한을 확인한다. | 대상 미리보기와 하위 부서 포함·제외 규칙의 전체 처리. 양쪽 색인이 준비되기 전 배포는 대기한다. | [자동 전달](core/src/main/java/com/ekl/core/distribution/blo/DistributionDeliveryBloImpl.java) · [전달 SQL](core/src/main/java/com/ekl/core/distribution/dao/DistributionDeliveryDaoImpl.java) · [수신함 조회](core/src/main/java/com/ekl/core/distribution/dao/DistributionInboxDaoImpl.java) · [Web 부서 지식함](web/src/pages/department-inbox/DepartmentInboxPage.tsx) |
| 관리·운영 | 같은 부서 문서·폴더 이동과 폴더 순환 차단, ACL 미리보기·독립 승인, 폐지 부서 승계의 2단계 승인, 배포 현황 및 실패 작업 재처리. | 다른 부서 이동, 합병·분할, 수동 관리 대상 후속 처리, 배포 대상 전체 규칙, 운영 관리 페이지의 상세 지표. | [ACL](core/src/main/java/com/ekl/common/acl/blo/PolicyChangeBloImpl.java) · [승계](core/src/main/java/com/ekl/common/organization/blo/DepartmentSuccessionBloImpl.java) · [작업](core/src/main/java/com/ekl/core/job/blo/JobOperationsBloImpl.java) · [운영 화면](web/src/pages/operations/OperationsPage.tsx) |
| 평가 관문 | 기록된 HOLDOUT PASS, ACL 누출 0건, 보안 통과를 확인해 현재 조직의 파이프라인을 전환한다. 같은 조직에서 전에 활성화한 버전으로 롤백할 수 있다. | 실모델 평가셋 실행과 MLflow 기록, 피드백 승격, 색인 준비 후 무중단 전환. | [활성화 로직](core/src/main/java/com/ekl/core/retrieval/blo/PipelineManagementBloImpl.java) · [평가 관문 SQL](core/src/main/java/com/ekl/core/retrieval/dao/PipelineManagementDaoImpl.java) |

### 화면과 상태를 해석할 때

- Web 실제 경로는 `/login`, `/assignments`, `/work`, `/documents`, `/voices`, `/cases`, `/query`, `/knowledge`, `/department-inbox`, `/operations`, `/style-guide`다. 검토 중 개발한 이미지 시안은 로컬 자료이며, 현재 화면은 원복한 기존 레이아웃에 기능을 연결한 상태다.
- 문서 작업은 `ParseRequested` → 파싱 → 게시 → `IndexRequested` → 문서 색인 준비 순이다. `IndexRetire`는 게시 회수·폐기·이전 색인 정리에 쓰인다. 조직에 활성 파이프라인이 없으면 문서 질의는 `AI_UNAVAILABLE`로 응답할 수 있다.
- VOC CSV는 `POST /voices/import`에서 UTF-8·최대 512 KiB·100행으로 받는다. 요청 결과는 접수·중복 건수이며, 접수된 VOC마다 아웃박스 이벤트를 만든다. 검증 오류는 반입 전체를 롤백한다.
- 협업은 현재 발령, 보안 등급, 정책과 템플릿의 `TASK_DEPARTMENTS` READ·COMMENT를 확인한다. 보낸 요청은 Case 상세, 받은 요청은 Case 화면의 전용 조회에 표시한다. 협업 상태로 얻은 권한은 해당 요청과 그 기록에 한정된다. 취소 후 대상 부서 조회에서 제외되며 일반 Case 상세, VOC 원문, 참고 문서 접근은 개별 권한으로 판단한다.
- 로컬에서 CSV 반입은 `VOICE_INTAKE_IMPORT` 역할, 원문 열람은 `READ_RAW` 역할과 Voice ACL, 협업은 Case 정책 템플릿의 `TASK_DEPARTMENTS` 두 항목과 대상 발령의 READ·COMMENT 역할이 필요하다. 검증용 템플릿과 역할은 격리 시험에 공급했다. 운영 DB의 기존 템플릿과 권한을 일괄 변경하는 마이그레이션은 없다.
- 지식 상신 시 최종 승인 단계와 `PLANNED` 배포 계획을 기록한다. 보완·반려 시 제출을 닫고 계획을 취소한다. 승인 시 `PUBLISHED`와 `QUEUED`를 기록하며, 수신함은 실제 전달 이후에 생성한다.
- 문서·지식 색인과 정리, VOC 정제, 수동·자동 배포와 재전달 작업자가 연결돼 있다. 기존 `KnowledgeDraftRequested`는 종결 Case에서 사용자가 초안을 만들면 완료 처리한다. 자동 초안 작업자와 종결 전 설정은 후속이다.
- ACL 편집은 기존 규칙과 적용 후 규칙을 비교한다. 확대 판정은 정책 관리자 독립 승인 뒤에 적용하며, 적용 전에 영향 대상과 정책을 다시 계산한다. 상속을 유지한 상태에서 물려받은 규칙을 바꾸려면 상속 해제를 먼저 선택한다.
- 조직 승계는 명시된 활성 부서로 폐지 부서의 관리 대상을 넘긴다. 동일 이름·제한 등급·예외 정책이 없는 0·1등급 문서·폴더는 소유 부서를 변경해도 기존 ACL을 유지한다. 다른 대상에는 보호 정보가 들어가지 않은 관리 항목을 남긴다.
- 승계 관리 역할은 `MANAGE_IDENTITY`, 소유 측 승인 역할은 발령 부서의 `DOCUMENT_MANAGE`, 정책 승인 역할은 `MANAGE_POLICY`다. 실패 작업 재처리는 `RETRY_JOB`과 원본 변경 권한을 확인한다. 새 파이프라인 관리 역할은 `MANAGE_PIPELINE`이다.
- 벡터 경로 검증은 `ekl-dummy-hash-v1` 런타임으로 등록한 개발용 임베딩 메타데이터와 pgvector를 사용한다. 활성화나 롤백은 게시 자료의 재색인을 예약한다. 작업자가 새 활성 파이프라인의 색인을 준비하는 동안 검색 가능 자료가 줄어들 수 있다.
- `401 SESSION_REQUIRED`는 재로그인, `403 ASSIGNMENT_REQUIRED`는 유효 발령 선택, `409 ASSIGNMENT_CHANGED`는 처리 중 소속 변경 감지, `403 CSRF_REQUIRED`는 CSRF 검사 실패를 의미한다.

## 3. 코드 리뷰 우선순위

아래 항목을 실제 코드와 시험에서 확인하고 발견한 결함에 근거를 붙인다.

1. **세션·발령 전환** 만료, 계정·재직 무효화, 발령 회수, 최초 요청과 동시 전환의 응답을 확인한다. Spring Security와 세션 필터의 순서, 로그인·`/me`·소속 선택·로그아웃 예외 경로, Web에서 이전 발령의 캐시·응답이 표시될 여지를 검토한다. [필터](core/src/main/java/com/ekl/common/auth/filter/SessionContextFilter.java) · [서비스 재검사](core/src/main/java/com/ekl/common/auth/service/LoginService.java) · [Web HTTP](web/src/common/api/client.ts) · [Web 세션](web/src/features/session/model/session.ts)
2. **ACL·검색·출처** 단건·목록·RAG·부서 지식함에서 권한을 잃은 자료의 제목·본문·건수·상태가 드러나는지 확인한다. ACL 및 발령의 유효 시각과 잠금 시점, 재귀 출처, 문서 버전 교체, AI 전달 전후 재검사에 주목한다. [ACL](core/src/main/java/com/ekl/common/acl/blo/AuthorizationBloImpl.java) · [RAG](core/src/main/java/com/ekl/core/retrieval/blo/DocumentQueryBloImpl.java) · [지식 조회](core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeWorkspaceBloImpl.java)
3. **상태 전이·동시성** 게시·회수·색인, 상신·보완·재상신·승인의 트랜잭션과 낙관적 잠금을 점검한다. 동일인의 별도 계정으로 자기 승인하는 경우, 요청 재시도, 제출 후 승인 대상 변경, 반려 시 배포 예약 취소를 확인한다. [문서 명령](core/src/main/java/com/ekl/common/document/blo/DocumentCommandBloImpl.java) · [결재](core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeReviewBloImpl.java) · [멱등 처리](core/src/main/java/com/ekl/common/support/blo/CommandBloImpl.java)
4. **배포·수신·실패 복구** 현재 정책과 일치하는 색인 준비, 중복 예약, 복수 발령, 수신 버전 고정과 열람 확인, 회수 이후 상태를 검토한다. 큐에 적재된 요청과 소비자 실행 상태를 추적한다. [배포 작업 SQL](core/src/main/java/com/ekl/core/distribution/dao/DistributionDeliveryDaoImpl.java) · [배포 명령](core/src/main/java/com/ekl/core/distribution/dao/DistributionCommandDaoImpl.java)
5. **VOC·Case 검토** CSV 재요청과 중복의 경계, 격리 건의 제안·분류 차단, 원문 조회 별도 ACL과 감사, 기존 Case에 VOC를 연결할 때 출처 교집합, 협업 권한의 취소와 필수 업무 종결 경합을 확인한다. [VOC 조회](core/src/main/java/com/ekl/core/voice/blo/VoiceWorkspaceBloImpl.java) · [협업 권한](core/src/main/java/com/ekl/common/acl/blo/AuthorizationBloImpl.java)
6. **원문·AI 서비스 경계** 원문 저장과 정제문 공개 조건, 파싱 실패·업로드 크기 제한, 서비스 인증·nonce·deadline, 출력·인용 검증과 로그에 비밀값·원문이 들어가는지 확인한다. 개발용 시연 로그인의 활성화 환경도 점검한다. [원본 저장소](core/src/main/java/com/ekl/common/support/service/LocalBlobStore.java) · [Java AI 클라이언트](core/src/main/java/com/ekl/core/ai/InternalAiClient.java) · [FastAPI](ai/app/main.py) · [Vite 프록시](web/vite.config.ts)
7. **회귀 시험** 실제 DB에서 검증한 부분과 모의·합성 상태에 의존한 부분을 구분하고, 우선 추가할 시험을 지목한다. [Core 통합 시험](core/src/test/java/com/ekl/core/CoreBootstrapTest.java) · [Web E2E](web/e2e/web.spec.ts) · [AI 시험](ai/tests/test_internal_api.py)

## 4. 검증 기록과 재현 조건

Core와 Web은 현재 작업 트리에서 검증했다. AI에는 이전 검증 결과를 기록했다.

| 파트 | 확인한 결과 | 재현 명령 |
| --- | --- | --- |
| Core | JAR 빌드, PostgreSQL 통합 시험 7개와 Java AI HTTP 계약 시험 1개 통과. V1~V27을 적용한다. VOC·Case 회귀, 실패 파싱 재처리, ACL 축소·독립 확대 승인과 하위 색인 전파, 같은 부서 이동·폴더 순환 차단, 폐지 승계, 수동 배포·재전달·열람 확인, 지식 색인·pgvector 권한 차단, HOLDOUT 관문과 롤백, 종결 Case 초안의 멱등성·별도 열람 권한·관련 부서 합의·결과 `VERIFIED`와 게시를 검증했다. | `core/`에서 `sh ./gradlew test bootJar` 또는 PowerShell `.\gradlew.bat test bootJar` |
| Web | 빌드, Vitest 2개, Playwright 5개 통과. Core 응답을 모의해 CSV 반입, 수동 접수와 분류, 필수 협업 요청·취소 및 Case 종결, 운영 화면의 재처리·파이프라인 활성화를 검증했다. 스타일 가이드는 반응형·키보드·axe를 검사한다. | `web/`에서 `npm.cmd run build`, `npm.cmd test`, `npm.cmd run test:e2e` |
| AI | 이전 검증의 FastAPI 시험 5개 통과. TXT·DOCX·텍스트 PDF·텍스트 없는 PDF, 서비스 인증·nonce, 더미 생성과 OpenAPI 계약을 검증했다. | 의존성을 설치한 `ai/`에서 `python -m pytest -q tests` |
| 로컬 세션 | 이전 실행에서 로그인·업무 소속 선택·문서함 진입·실제 Core 질의 요청을 확인했다. 활성 파이프라인 미설정 환경에서 질의는 답변 준비 실패를 반환했다. | [Core 실행](core/README.md) · [Web 실행](web/README.md) · [AI 실행](ai/README.md) |

- **시험용 선행 조건** Core 통합 시험은 테스트 DB에서 게시 지식의 청킹과 개발용 pgvector 적재를 실행했다. 일부 배포 시험은 색인 준비 상태를 픽스처로 만들었다. 질의 시험은 주입된 더미 생성 포트를 사용했고, 별도 Java 시험에서 HTTP 생성 계약을 검증했다. Web·Core·FastAPI를 함께 띄운 운영 데이터 종단간 시험과 실모델 평가셋 실행은 후속이다.
- **원격만 접근하는 경우** Core 빌드에는 로컬 `db/`의 V1~V21 마이그레이션이 필요하고, SQL 스모크 테스트도 `db/`를 읽는다. `db/`, 상세 설계 `plan/`, 파트별 `PROMPT.md`는 Git에서 제외돼 있다. 원격만 있는 리뷰 환경에서는 정적 검토부터 진행하고 시험 재현 범위를 기록한다. 비밀값은 실행 환경에서 공급한다.

## 5. 변경 이력과 후속 순서

| 커밋 | 주요 변경 |
| --- | --- |
| `2c7966d` | 서버 코드 1차. Java 패키지·서비스 구조·인증·권한·업무 기반 |
| `9a88938` | VOC·Case 기능과 업무 화면 연결 |
| `76f644a` | Core–AI 문서 파싱과 더미 생성 연동 |
| `d581086` | 문서 키워드 색인과 권한 기반 질의 |
| `68fac18` | 세션 필터, 문서 기반 지식 결재·배포, 부서 지식함 및 Web 연동 |

| 단계 | 현재 상태와 후속 작업 |
| --- | --- |
| 2. 지식 결재·배포 | 문서 기반 결재·배포와 종결 Case의 요청형 초안·합의·최종 결과 검증을 연결했다. 종결 전 요청 설정, 자동 초안 작업자와 결재선 수기 조정은 후속이다. |
| 3. VOC·Case | 접수·분류·협업 핵심 흐름을 구현했다. 메인 부서 이관과 ACL 변경, 격리 재처리는 운영 작업과 함께 검토한다. |
| 4. 관리·운영 | ACL 변경과 독립 승인, 같은 부서 이동, 폐지 승계, 배포 현황과 재처리를 연결했다. 교차 부서 이관·합병·분할·수동 관리 대상 처리와 전체 운영 화면은 후속이다. |
| 5. 검색·평가 | 지식 색인, 더미 임베딩 Hybrid와 평가 관문 활성화·롤백을 연결했다. 모델 기반 평가 실행·품질 비교와 실제 모델 연결은 후속이다. |

새 Web 시안은 실제 업무 흐름을 검토한 뒤 진행한다. Claude 리뷰에는 이 문서와 최신 코드·시험을 함께 제공한다.

[공개 컨셉서](docs/Enterprise_Knowledge_Loop_Concept_and_Composition_v1.md) · [아키텍처 그림](architecture/architecture.svg) · [개발 이력](review/retrospective/development-history.md). 로컬 검토 환경에서는 `plan/`의 기획서·화면설계서·데이터권한설계서·검증계획서와 `core/PROMPT.md`·`web/PROMPT.md`를 함께 대조한다.

### Case 기반 지식화

종결 Case의 메인 담당자가 화면에서 초안을 만들면 같은 Case에 한 버전을 연결한다. 정상 처리 결과를 사용하고, 조치 없이 종료한 건은 적용 조건을 받아 `NO_ACTION` 결과를 만든다. Case 출처 의존과 보안 등급을 유지한다. 상신하면 완료된 협업 부서별 합의가 먼저 열리고, 합의가 끝나면 최종 승인자가 결과 검증·게시·색인과 배포 예약을 처리한다. 협업 부서 승인자에게는 독립된 원장·출처 읽기 권한이 필요하다. [Case 초안](core/src/main/java/com/ekl/core/knowledge/blo/CaseKnowledgeBloImpl.java) · [결재](core/src/main/java/com/ekl/core/knowledge/blo/KnowledgeReviewBloImpl.java)

## 6. Claude에 전달할 요청문

> Enterprise Knowledge Loop의 현재 작업 트리를 코드 리뷰해 줘. 비교 기준 커밋은 `68fac18`이야. 먼저 프로젝트 루트의 `CODE_REVIEW_HANDOFF.md`를 읽고 구현 범위와 미구현 항목을 파악한 뒤 실제 Core·Web·AI 코드, SQL 마이그레이션과 테스트를 대조해 줘. 결과는 리뷰 보고서로 작성해 줘.
>
> 세션·발령 회수, ACL 확대 승인 및 하위·색인 전파, 폐지 승계의 관리 권한과 열람 권한, 배포·재처리의 트랜잭션부터 봐 줘. 키워드와 벡터 양쪽의 사전 권한 제한, 출처 재검사, 같은 조직·버전의 평가 관문, 판정 이후 색인 전환 시점도 검토해 줘. Case 초안이 종결 결과와 같은 보안 등급·출처 의존을 유지하는지, 관련 부서 합의로 열람 권한이 확대되지 않는지, 결과 검증과 게시가 함께 롤백되는지 확인해 줘.
>
> 지적 사항은 심각도 순으로 작성하고, 각 항목에 **파일 경로와 줄 번호, 발생 조건, 사용자·데이터에 미치는 영향, 수정 방향, 필요한 회귀 시험**을 적어 줘. 알려진 미구현 항목과 현재 코드의 결함을 구분해 줘. 실행한 테스트의 명령과 결과, 자료나 환경 제약으로 재현할 수 없었던 범위를 명시해 줘. 마지막에 먼저 고칠 항목 세 개를 요약해 줘.
