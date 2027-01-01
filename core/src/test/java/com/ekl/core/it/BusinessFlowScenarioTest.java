// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S008] 2026-11-29 합의 부서 열람자가 없는 지식 상신 차단
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S010] 2026-11-29 문서 게시·회수 권한을 선택 발령 기준으로 판정
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S014] 2026-11-29 파이프라인 전환 중 이전 색인으로 검색 유지
// [S016] 2026-11-29 승인 대상에 실제 배포 대상 해시 포함
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S018] 2026-11-29 지식 상신 회수
// [S019] 2026-11-29 조직 승계 시 폐지 부서 규칙을 승계 부서로 이관
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S022] 2026-11-29 배포 대상 미리보기
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S024] 2026-11-29 지식화를 종결 옵션으로
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S029] 2026-11-29 세션 속성 동시 저장 시 500 오류 수정
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S037] 2026-11-30 허용 범위 일괄 계산
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
// [S082] 2026-12-30 문서 성격 제안과 사람 확정
// [S099] 2027-01-01 업무 예외 타입으로 확인
// [S103] 2027-01-01 시험에서만 쓰던 Service(조회 위임 15개)를 지우고 시험은 BLO 인터페이스로 확인
// [S107] 2027-01-01 기본 조회 템플릿(BaseBlo get·list)이 개별 권한 판정과 같은 행만 읽는지 확인
// [S109] 2027-01-01 목록·상세 양방향 같음, 조회용 연결 행이 없는 참조는 목록·상세 모두 닫힘
package com.ekl.core.it;

import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.document.port.DocumentParsingPort.ParseStatus;
import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.document.port.DocumentParsingPort.ParsedSegment;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.test.context.jdbc.Sql;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 업무 흐름 시나리오: 로그인·발령 선택부터 문서, VOC 이슈, 검색·질의, 지식 결재·배포까지 실제 HTTP API로 이어서
 * 실행하고, 그 결과 데이터 전체에 대해 권한 판정(개별·일괄·검색 필터)이 서로 같은지 확인한다. 단계 구현은 영역별
 * Steps 클래스에 있다.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BusinessFlowScenarioTest extends IntegrationTestBase {
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.session.FindByIndexNameSessionRepository<? extends org.springframework.session.Session> sessionRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ekl.common.auth.service.LoginService loginService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ekl.common.document.blo.DocumentBlo documentRows;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ekl.core.issue.blo.IssueBlo issueRows;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ekl.common.acl.dao.PolicyGraphDao policyGraph;
    private AccessSteps access;
    private IssueSteps issues;
    private RetrievalSteps retrievalSteps;
    private KnowledgeSteps knowledgeSteps;

    @BeforeEach
    void steps() {
        access = new AccessSteps(this);
        issues = new IssueSteps(this);
        retrievalSteps = new RetrievalSteps(this);
        knowledgeSteps = new KnowledgeSteps(this);
    }

    @Test
    @Order(1)
    @Sql({"/login-fixtures.sql", "/document-access-fixtures.sql"})
    void localSessionsPersistAndServiceLogsOmitInputData() throws Exception {
        var organizationId = loginFixtureId(1);
        var accountId = loginFixtureId(21);
        var password = "test-only-credential-canary";
        var encoderHash = passwords.encode(password);
        jdbc.update("""
                insert into iam.account_credentials(account_id, credential_type, password_hash)
                values (?, 'LOCAL_PASSWORD', ?), (?, 'LOCAL_PASSWORD', ?)
                """, accountId, encoderHash, loginFixtureId(22), encoderHash);

        var client = HttpClient.newHttpClient();
        var documentId = loginFixtureId(54);
        var documentPath = "/api/v1/documents/" + documentId;
        assertThat(authRequest(client, "GET", documentPath, null, null, null).statusCode()).isIn(401, 403);
        var loginJson = """
                {"organization_id":"%s","employee_number":"00042","password":"%s"}
                """.formatted(organizationId, password);
        var preLogin = csrf(client, null);
        try (var logs = new ServiceLogCapture()) {
            assertThat(authRequest(client, "POST", "/api/v1/sessions", loginJson, preLogin.cookie(), null)
                    .statusCode()).isEqualTo(403);
            assertThat(authRequest(client, "POST", "/api/v1/sessions",
                    loginJson.replace(password, "wrong-credential-canary"), preLogin.cookie(), preLogin)
                    .statusCode()).isEqualTo(401);
            access.exerciseLoginThrottle(client, organizationId);

            var login = authRequest(client, "POST", "/api/v1/sessions", loginJson, preLogin.cookie(), preLogin);
            assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
            var loginBody = JSON.readTree(login.body());
            assertThat(loginBody.get("employeeNumber").asString()).isEqualTo("00042");
            assertThat(loginBody.get("assignmentId").isNull()).isTrue();
            var authenticatedCookie = cookie(login);
            assertThat(authenticatedCookie).isNotEqualTo(preLogin.cookie());
            assertThat(login.headers().allValues("Set-Cookie")).anyMatch(value ->
                    value.contains("Secure") && value.contains("HttpOnly"));
            assertThat(authRequest(client, "GET", "/api/v1/me", null, preLogin.cookie(), null)
                    .statusCode()).isIn(401, 403);
            assertThat(authRequest(client, "GET", "/api/v1/me/assignments", null, authenticatedCookie, null)
                    .body()).contains(loginFixtureId(41).toString(), loginFixtureId(42).toString())
                    .doesNotContain(loginFixtureId(43).toString());
            var assignmentRequired = authRequest(client, "GET", documentPath, null, authenticatedCookie, null);
            assertThat(assignmentRequired.statusCode()).isEqualTo(403);
            assertThat(JSON.readTree(assignmentRequired.body()).get("code").asString()).isEqualTo("ASSIGNMENT_REQUIRED");

            // A fresh session gets its CSRF token from several screen requests at once; none may fail (upsert).
            var parallel = new java.util.ArrayList<java.util.concurrent.CompletableFuture<Integer>>();
            for (int i = 0; i < 8; i++) {
                parallel.add(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return authRequest(client, "GET", "/api/v1/authentication/csrf", null, authenticatedCookie, null)
                                .statusCode();
                    } catch (Exception failure) {
                        throw new IllegalStateException(failure);
                    }
                }));
            }
            assertThat(parallel.stream().map(java.util.concurrent.CompletableFuture::join).toList()).containsOnly(200);
            var authenticatedCsrf = csrf(client, authenticatedCookie);
            var assignmentBody = """
                    {"assignment_id":"%s","expected_revision":1}
                    """;
            assertThat(authRequest(client, "PUT", "/api/v1/sessions/current/assignment",
                    assignmentBody.formatted(loginFixtureId(43)), authenticatedCookie, authenticatedCsrf)
                    .statusCode()).isEqualTo(403);
            var selected = authRequest(client, "PUT", "/api/v1/sessions/current/assignment",
                    assignmentBody.formatted(loginFixtureId(42)), authenticatedCookie, authenticatedCsrf);
            assertThat(selected.statusCode()).as(selected.body()).isEqualTo(200);
            assertThat(JSON.readTree(selected.body()).get("contextRevision").asLong()).isEqualTo(2L);
            assertThat(authRequest(client, "PUT", "/api/v1/sessions/current/assignment",
                    assignmentBody.formatted(loginFixtureId(41)), authenticatedCookie, authenticatedCsrf)
                    .statusCode()).isEqualTo(409);
            // [S066] The session context is in the Redis session, not in a database table.
            var meAfterSwitch = authRequest(client, "GET", "/api/v1/me", null, authenticatedCookie, null);
            assertThat(JSON.readTree(meAfterSwitch.body()).get("assignmentId").asString())
                    .isEqualTo(loginFixtureId(42).toString());
            assertThat(sessionRepository.findByPrincipalName(accountId.toString())).hasSize(1);
            assertThat(jdbc.queryForObject("select to_regclass('iam.http_sessions') is null and to_regclass('iam.session_contexts') is null",
                    Boolean.class)).isTrue();

            var noRole = authRequest(client, "GET", documentPath, null, authenticatedCookie, null);
            assertThat(noRole.statusCode()).isEqualTo(404);
            assertThat(noRole.body()).doesNotContain("ACL-filtered operating manual");
            var noList = authRequest(client, "GET", "/api/v1/documents", null, authenticatedCookie, null);
            assertThat(noList.statusCode()).isEqualTo(200);
            assertThat(JSON.readTree(noList.body()).get("items").size()).isZero();
            var switchToPrimary = authRequest(client, "PUT", "/api/v1/sessions/current/assignment",
                    assignmentBody.formatted(loginFixtureId(41)).replace(":1", ":2"),
                    authenticatedCookie, authenticatedCsrf);
            assertThat(switchToPrimary.statusCode()).as(switchToPrimary.body()).isEqualTo(200);
            var detail = authRequest(client, "GET", documentPath, null, authenticatedCookie, null);
            assertThat(detail.statusCode()).as(detail.body()).isEqualTo(200);
            var detailJson = JSON.readTree(detail.body());
            assertThat(detailJson.get("document").get("title").asString()).isEqualTo("ACL-filtered operating manual");
            assertThat(detailJson.get("versions").get(0).get("versionNumber").asInt()).isEqualTo(2);
            assertThat(detailJson.get("versions").get(1).get("parseStatus").asString()).isEqualTo("PARSED");
            assertThat(detailJson.get("policy").get("classificationLevel").asInt()).isEqualTo(1);
            var visible = authRequest(client, "GET", "/api/v1/documents?view=RECENT", null, authenticatedCookie, null);
            assertThat(visible.statusCode()).as(visible.body()).isEqualTo(200);
            assertThat(visible.body()).contains("ACL-filtered operating manual").doesNotContain(loginFixtureId(57).toString());
            assertThat(jdbc.queryForObject("""
                    select count(*) from audit.audit_events
                    where actor_id = ? and target_resource_id = ? and decision = 'ALLOW' and action = 'READ'
                    """, Integer.class, accountId, documentId)).isEqualTo(1);

            jdbc.update("""
                    insert into iam.resource_dependencies(resource_id, depends_on_resource_id) values (?, ?)
                    """, documentId, loginFixtureId(57));
            // What Core does after it records a reference: the lookup rows lists and details both read.
            policyGraph.refreshDependencies(List.of(documentId));
            assertThat(authRequest(client, "GET", documentPath, null, authenticatedCookie, null)
                    .statusCode()).isEqualTo(404);
            var restricted = authRequest(client, "GET", "/api/v1/documents?view=RECENT", null, authenticatedCookie, null);
            assertThat(restricted.statusCode()).isEqualTo(200);
            assertThat(JSON.readTree(restricted.body()).get("items").size()).isZero();
            assertThat(jdbc.queryForObject("""
                    select count(*) from audit.audit_events where actor_id = ? and target_resource_id = ?
                    and decision = 'DENY' and reason_code = 'SOURCE_READ_REQUIRED'
                    """, Integer.class, accountId, documentId)).isEqualTo(1);

            access.exerciseNoReader(client, authenticatedCookie, authenticatedCsrf, documentId);
            exerciseWriteFlows(client, authenticatedCookie, authenticatedCsrf);
            access.exerciseSuccession(client, authenticatedCookie, authenticatedCsrf);
            // Data written by the service flows above (moves, inheritance, sources, emergency access, succession).
            assertSearchFilterMatchesEvaluation();

            jdbc.update("update iam.assignments set status = 'ENDED', valid_to = now() where id = ?", loginFixtureId(41));
            var ended = authRequest(client, "GET", "/api/v1/documents", null, authenticatedCookie, null);
            assertThat(ended.statusCode()).isEqualTo(403);
            assertThat(JSON.readTree(ended.body()).get("code").asString()).isEqualTo("ASSIGNMENT_REQUIRED");
            var stillSignedIn = authRequest(client, "GET", "/api/v1/me", null, authenticatedCookie, null);
            assertThat(stillSignedIn.statusCode()).isEqualTo(200);
            assertThat(JSON.readTree(stillSignedIn.body()).get("assignmentId").isNull()).isTrue();

            jdbc.update("update iam.users set auth_version = auth_version + 1 where id = ?", accountId);
            var revoked = authRequest(client, "GET", "/api/v1/documents", null, authenticatedCookie, null);
            assertThat(revoked.statusCode()).isEqualTo(401);
            assertThat(JSON.readTree(revoked.body()).get("code").asString()).isEqualTo("SESSION_REQUIRED");
            assertThat(authRequest(client, "GET", "/api/v1/me", null, authenticatedCookie, null)
                    .statusCode()).isEqualTo(401);
            assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null,
                    authenticatedCookie, authenticatedCsrf).statusCode()).isEqualTo(204);
            assertThat(sessionRepository.findByPrincipalName(accountId.toString())).isEmpty();

            var secondCsrf = csrf(client, null);
            var autoSelected = authRequest(client, "POST", "/api/v1/sessions", loginJson.replace("00042", "00043"),
                    secondCsrf.cookie(), secondCsrf);
            assertThat(autoSelected.statusCode()).as(autoSelected.body()).isEqualTo(200);
            assertThat(JSON.readTree(autoSelected.body()).get("assignmentId").asString())
                    .isEqualTo(loginFixtureId(43).toString());
            var secondCookie = cookie(autoSelected);
            // [S068] Account left or was disabled (account change, daily HR sync): its sessions end at once on every server.
            assertThat(loginService.endSessions(java.util.List.of(loginFixtureId(22)))).isEqualTo(1);
            assertThat(authRequest(client, "GET", "/api/v1/me", null, secondCookie, null).statusCode()).isEqualTo(401);
            assertThat(sessionRepository.findByPrincipalName(loginFixtureId(22).toString())).isEmpty();

            assertThat(documents.findReadable(loginFixtureId(1), null)).isEmpty();
            assertThat(logs.messages).anyMatch(line -> line.contains("method=authenticate outcome=SUCCESS")
                    && line.contains("duration_ms="));
            assertThat(logs.messages).anyMatch(line -> line.contains("method=authenticate outcome=FAILURE")
                    && line.contains("error_type=UnauthorizedException"));
            assertThat(logs.messages).anyMatch(line ->
                    line.contains("service=LoginServiceImpl method=endSessions outcome=SUCCESS"));
            assertThat(logs.messages).noneMatch(line -> line.contains(password)
                    || line.contains("wrong-credential-canary") || line.contains(accountId.toString())
                    || line.contains("Document contents canary") || line.contains("VOC body canary"));
        }
    }

    private void exerciseWriteFlows(HttpClient client, String cookie, Csrf token) throws Exception {
        var department = loginFixtureId(2);
        var actor = loginFixtureId(21);
        var folderBody = """
                {"owner_department_id":"%s","name":"Write test folder","classification_level":2}
                """.formatted(department);
        var createFolder = keyedRequest(client, "/api/v1/document-folders", folderBody, cookie, token, "folder-1");
        assertThat(createFolder.statusCode()).as(createFolder.body()).isEqualTo(201);
        var folder = UUID.fromString(JSON.readTree(createFolder.body()).get("folder_id").asString());
        var duplicate = keyedRequest(client, "/api/v1/document-folders", folderBody, cookie, token, "folder-1");
        assertThat(duplicate.statusCode()).isEqualTo(201);
        assertThat(duplicate.body()).contains(folder.toString());
        assertThat(keyedRequest(client, "/api/v1/document-folders", folderBody.replace("Write test", "Different"),
                cookie, token, "folder-1").statusCode()).isEqualTo(409);
        var folderPath = "/api/v1/document-folders/" + folder;
        assertThat(authRequest(client, "PATCH", folderPath, """
                {"name":"Renamed folder","expected_version":0}
                """, cookie, token).statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "PATCH", folderPath, """
                {"name":"Stale rename","expected_version":0}
                """, cookie, token).statusCode()).isEqualTo(409);
        var secondFolder = keyedRequest(client, "/api/v1/document-folders",
                folderBody.replace("Write test folder", "Second test folder"), cookie, token, "folder-2");
        assertThat(secondFolder.statusCode()).as(secondFolder.body()).isEqualTo(201);
        var foldersPath = "/api/v1/document-folders?owner_department_id=" + department + "&limit=1";
        var firstPage = authRequest(client, "GET", foldersPath, null, cookie, null);
        assertThat(firstPage.statusCode()).as(firstPage.body()).isEqualTo(200);
        var firstFolders = JSON.readTree(firstPage.body());
        assertThat(firstFolders.get("items").size()).isEqualTo(1);
        assertThat(firstFolders.get("nextCursor").isNull()).isFalse();
        var nextPage = authRequest(client, "GET", foldersPath + "&cursor=" + firstFolders.get("nextCursor").asString(),
                null, cookie, null);
        assertThat(nextPage.statusCode()).as(nextPage.body()).isEqualTo(200);
        var nextFolders = JSON.readTree(nextPage.body());
        assertThat(nextFolders.get("items").size()).isEqualTo(1);
        assertThat(nextFolders.get("nextCursor").isNull()).isTrue();
        assertThat(nextFolders.get("items").get(0)).isNotEqualTo(firstFolders.get("items").get(0));

        var previewBody = """
                {"owner_department_id":"%s","classification_level":2,"folder_id":"%s"}
                """.formatted(department, folder);
        var preview = authRequest(client, "POST", "/api/v1/documents/policy-preview", previewBody, cookie, token);
        assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
        assertThat(preview.body()).contains("INHERITED", "Renamed folder", "READ").doesNotContain(loginFixtureId(52).toString());
        assertThat(authRequest(client, "POST", "/api/v1/documents/policy-preview",
                previewBody.replace(folder.toString(), UUID.randomUUID().toString()), cookie, token).statusCode()).isEqualTo(404);

        var upload = uploadTextDocument(client, cookie, token, folder, department);
        assertThat(upload.statusCode()).as(upload.body()).isEqualTo(202);
        var document = UUID.fromString(JSON.readTree(upload.body()).get("document_id").asString());
        var folderDocuments = authRequest(client, "GET", "/api/v1/documents?folder_id=" + folder, null, cookie, null);
        assertThat(folderDocuments.statusCode()).as(folderDocuments.body()).isEqualTo(200);
        assertThat(folderDocuments.body()).contains(document.toString());
        var version = jdbc.queryForObject("select current_version_id from intake.documents where id = ?", UUID.class,
                document);
        assertThat(jdbc.queryForObject("""
                select p.acl_id = f.acl_id and p.acl_origin = 'INHERITED'
                from iam.resource_policies p join iam.resource_policies f on f.resource_id = p.parent_resource_id
                where p.resource_id = ?
                """, Boolean.class, document)).isTrue();
        assertThat(authRequest(client, "DELETE", folderPath, null, cookie, token).statusCode()).isEqualTo(409);
        var documentPath = "/api/v1/documents/" + document;
        var publish = documentPath + "/versions/" + version + "/publish";
        var versionOne = "{\"expected_version\":1}";
        assertThat(keyedRequest(client, publish, versionOne, cookie, token, "publish-1").statusCode()).isEqualTo(409);
        var originalJob = parseJobs.claim().orElseThrow();
        assertThat(originalJob.version()).isEqualTo(version);
        assertThat(parseJobs.input(originalJob).orElseThrow().mime()).isEqualTo("text/plain");
        parseJobs.fail(originalJob, "AI_UNAVAILABLE", false);
        var jobPath = "/api/v1/jobs/" + originalJob.id();
        var failed = authRequest(client, "GET", jobPath, null, cookie, null);
        assertThat(failed.statusCode()).as(failed.body()).isEqualTo(200);
        assertThat(JSON.readTree(failed.body()).get("state").asString()).isEqualTo("FAILED");
        var retryBody = "{\"reason\":\"Restore parser availability\"}";
        var requeued = keyedRequest(client, jobPath + "/retry", retryBody, cookie, token, "parser-retry");
        assertThat(requeued.statusCode()).as(requeued.body()).isEqualTo(202);
        assertThat(keyedRequest(client, jobPath + "/retry", retryBody, cookie, token, "parser-retry").body())
                .isEqualTo(requeued.body());
        assertThat(authRequest(client, "GET", "/api/v1/operations", null, cookie, null).body())
                .contains(originalJob.id().toString()).doesNotContain("Document contents canary");
        var retry = parseJobs.claim().orElseThrow();
        assertThat(retry.id()).isEqualTo(originalJob.id());
        assertThat(retry.lease()).isNotEqualTo(originalJob.lease());
        var parsed = new ParsedDocument(ParseStatus.PARSED,
                List.of(new ParsedSegment(null, 1, "Document contents canary")));
        parseJobs.succeed(originalJob, parsed);
        assertThat(jdbc.queryForObject("select parse_status from intake.document_versions where id = ?",
                String.class, version)).isEqualTo("PENDING");
        parseJobs.succeed(retry, parsed);
        assertThat(jdbc.queryForObject("""
                select parse_result -> 0 ->> 'text' from intake.document_versions where id = ?
                """, String.class, version)).isEqualTo("Document contents canary");
        assertThat(jdbc.queryForObject("select state from ops.outbox where event_id = ?",
                String.class, retry.id())).isEqualTo("SUCCEEDED");
        exerciseDocumentCategory(client, cookie, token, document, version);
        var published = keyedRequest(client, publish, versionOne, cookie, token, "publish-1");
        assertThat(published.statusCode()).as(published.body()).isEqualTo(202);
        assertThat(keyedRequest(client, publish, versionOne, cookie, token, "publish-1").body())
                .isEqualTo(published.body());
        retrievalSteps.exerciseDocumentQuery(client, cookie, token, document, folder, version, actor);
        // [S083] neighbour text and category lookups used by the evaluated context options
        var chunks = jdbc.queryForList("""
                select c.id from knowledge.chunks c join knowledge.index_revisions i on i.id = c.index_revision_id
                 where i.document_version_id = ? and i.superseded_at is null order by c.ordinal
                """, UUID.class, version);
        assertThat(chunks).isNotEmpty();
        assertThat(documentQueries.neighbors(chunks.subList(0, 1), 400)).anySatisfy(near -> {
            assertThat(near.chunk()).isEqualTo(chunks.get(0));
            assertThat(near.distance()).isZero();
            assertThat(near.text()).contains("canary");
        });
        assertThat(documentQueries.documentCategories(List.of(version))).containsKey(version);
        knowledgeSteps.exerciseKnowledgeAndDistribution(client, cookie, token, version, department, actor);
        retrievalSteps.exercisePipelineAndPolicy(client, cookie, token, document, folder, version);
        access.exerciseEmergencyAccess(client, cookie, token, document);
        issues.exerciseVoiceAndCase(client, cookie, token, document, version);
        var versionsPath = documentPath + "/versions";
        var documentBlob = jdbc.queryForObject("select blob_key from intake.document_versions where id = ?",
                String.class, version);
        assertThat(Files.readString(blobRoot.resolve(documentBlob))).isEqualTo("Document contents canary");
        assertThat(uploadTextVersion(client, cookie, token, versionsPath, "Document contents canary").statusCode())
                .isEqualTo(409);
        var appended = uploadTextVersion(client, cookie, token, versionsPath, "Second version canary");
        assertThat(appended.statusCode()).as(appended.body()).isEqualTo(202);
        var nextVersion = jdbc.queryForObject("select current_version_id from intake.documents where id = ?",
                UUID.class, document);
        assertThat(nextVersion).isNotEqualTo(version);
        jdbc.update("update intake.document_versions set parse_status = 'PARSED' where id = ?", nextVersion);
        var replacement = keyedRequest(client, versionsPath + "/" + nextVersion + "/publish",
                "{\"expected_version\":3}", cookie, token, "publish-2");
        assertThat(replacement.statusCode()).as(replacement.body()).isEqualTo(202);
        access.exercisePublisherAssignment(client, document, versionsPath + "/" + nextVersion + "/unpublish");
        assertThat(jdbc.queryForObject("select publish_state from intake.document_versions where id = ?",
                String.class, version)).isEqualTo("RETIRED");
        var withdrawal = authRequest(client, "POST", versionsPath + "/" + nextVersion + "/unpublish",
                "{\"expected_version\":4}", cookie, token);
        assertThat(withdrawal.statusCode()).as(withdrawal.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select published_version_id from intake.documents where id = ?", UUID.class,
                document)).isNull();
        var retireIndex = indexJobs.claim("IndexRetire").orElseThrow();
        indexJobs.handle(retireIndex, "IndexRetire");
        assertThat(jdbc.queryForObject("""
                select count(*) from knowledge.index_revisions where document_id = ? and superseded_at is not null
                """, Integer.class, document)).isGreaterThanOrEqualTo(1);
        assertThat(authRequest(client, "GET", documentPath, null, cookie, null).statusCode()).isEqualTo(200);

        var nested = keyedRequest(client, "/api/v1/document-folders", """
                {"owner_department_id":"%s","parent_id":"%s","name":"Nested move target"}
                """.formatted(department, folder), cookie, token, "nested-folder");
        assertThat(nested.statusCode()).as(nested.body()).isEqualTo(201);
        var nestedId = JSON.readTree(nested.body()).get("folder_id").asString();
        var folderVersion = jdbc.queryForObject("select row_version from iam.resource_policies where resource_id = ?",
                Long.class, folder);
        var cycle = """
                {"target_folder_id":"%s","reason":"Prevent loop","expected_version":%d}
                """.formatted(nestedId, folderVersion);
        assertThat(authRequest(client, "POST", folderPath + "/move", cycle, cookie, token).statusCode()).isEqualTo(409);
        var move = """
                {"target_folder_id":"%s","reason":"Organize published document","expected_version":5}
                """.formatted(nestedId);
        var moved = authRequest(client, "POST", documentPath + "/move", move, cookie, token);
        assertThat(moved.statusCode()).as(moved.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select folder_id from intake.documents where id = ?", UUID.class, document))
                .isEqualTo(UUID.fromString(nestedId));
        assertThat(authRequest(client, "POST", documentPath + "/retire", """
                {"reason":"Test disposal","expected_version":6}
                """, cookie, token).statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "GET", documentPath, null, cookie, null).statusCode()).isEqualTo(404);
        assertThat(authRequest(client, "DELETE", "/api/v1/document-folders/" + nestedId, null, cookie, token).statusCode()).isEqualTo(204);
        assertThat(authRequest(client, "DELETE", folderPath, null, cookie, token).statusCode()).isEqualTo(204);
        issues.exerciseTriageSuggestion(client, cookie, token);
        issues.exerciseAssistant(client, cookie, token);
    }

    /**
     * Runs after the scenario so it compares every resource the flows created. Batch evaluation of searchable and readable resources decides exactly like single checks (review P2-7). */
    /**
     * [S082] The parsed version gets a category suggestion once; the uploader confirms a category, with a reason when it
     * differs from the suggestion, and a stale confirmation is refused.
     */
    private void exerciseDocumentCategory(HttpClient client, String cookie, Csrf token, UUID document, UUID version)
            throws Exception {
        var path = "/api/v1/documents/" + document;
        var before = JSON.readTree(authRequest(client, "GET", path, null, cookie, null).body()).get("category");
        assertThat(before.get("category").isNull()).isTrue();
        assertThat(before.get("suggestion").isNull()).isTrue();
        assertThat(before.get("decide").asBoolean()).isTrue();
        var job = categories.next(List.of()).orElseThrow();
        assertThat(job.version()).isEqualTo(version);
        assertThat(job.text()).contains("Document contents canary");
        var suggestion = categoryFlow.suggest(job);
        assertThat(categories.store(job, suggestion)).isTrue();
        assertThat(categories.store(job, suggestion)).isFalse();
        assertThat(categories.next(List.of())).isEmpty();
        var shown = JSON.readTree(authRequest(client, "GET", path, null, cookie, null).body()).get("category");
        assertThat(shown.get("category").isNull()).isTrue();
        assertThat(shown.get("suggestion").get("category").asString()).isEqualTo("INCIDENT");

        var category = path + "/category";
        var noReason = authRequest(client, "POST", category, "{\"category\":\"PROCEDURE\"}", cookie, token);
        assertThat(noReason.statusCode()).as(noReason.body()).isEqualTo(422);
        assertThat(authRequest(client, "POST", category, "{\"category\":\"SECRET\"}", cookie, token).statusCode())
                .isEqualTo(422);
        var changed = authRequest(client, "POST", category,
                "{\"category\":\"PROCEDURE\",\"reason\":\"Steps for operators\"}", cookie, token);
        assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
        assertThat(JSON.readTree(changed.body()).get("overrideReason").asString()).isEqualTo("Steps for operators");
        var stale = authRequest(client, "POST", category, "{\"category\":\"INCIDENT\"}", cookie, token);
        assertThat(stale.statusCode()).as(stale.body()).isEqualTo(409);
        var accepted = authRequest(client, "POST", category,
                "{\"category\":\"INCIDENT\",\"expected_category\":\"PROCEDURE\",\"reason\":\"ignored\"}", cookie, token);
        assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(200);
        assertThat(jdbc.queryForMap("""
                select category, category_override_reason, category_decided_by is not null as decided
                  from intake.documents where id = ?
                """, document)).containsEntry("category", "INCIDENT").containsEntry("decided", true)
                .containsEntry("category_override_reason", null);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit.audit_events where action = 'DOCUMENT_CATEGORY_DECIDE' and target_resource_id = ?
                """, Integer.class, document)).isEqualTo(2);
        // Confirming a category is not a document change: the row version the next publish expects stays the same.
        assertThat(jdbc.queryForObject("select row_version from intake.documents where id = ?", Long.class, document))
                .isEqualTo(1L);
    }

    @Test
    @Order(2)
    void batchAuthorizationMatchesSingleChecks() {
        var sessions = jdbc.query("""
                select a.organization_id, u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                 where a.status = 'ACTIVE'
                """, (rs, i) -> new com.ekl.framework.session.SessionContext(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), 0));
        assertThat(sessions).isNotEmpty();
        int compared = 0;
        for (var session : sessions) {
            for (var type : List.of("DOCUMENT", "KNOWLEDGE_VERSION", "ISSUE")) {
                var ids = jdbc.queryForList("""
                        select p.resource_id from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                         where p.organization_id = ? and r.resource_type = ? order by p.resource_id
                        """, UUID.class, session.organizationId(), type);
                var searchable = authorization.searchableScopes(session, ids, type).stream()
                        .map(com.ekl.common.acl.ResourceSearchScope::resourceId).collect(java.util.stream.Collectors.toSet());
                var readable = authorization.readableScopes(session, ids, type).keySet();
                for (var id : ids) {
                    var read = authorization.check(session, id, type, "READ");
                    var search = authorization.check(session, id, type, "SEARCH");
                    boolean single = read.allowed() && !read.emergency();
                    assertThat(readable.contains(id)).as("READ %s %s for %s", type, id, session.accountId()).isEqualTo(single);
                    assertThat(searchable.contains(id)).as("SEARCH %s %s for %s", type, id, session.accountId())
                            .isEqualTo(single && search.allowed());
                    compared++;
                }
            }
        }
        assertThat(compared).isPositive();
        int templateRows = 0;
        for (var session : sessions) {
            templateRows += assertTemplateReadsMatchChecks(session, "DOCUMENT", documentRows,
                    com.ekl.common.document.DocumentRow::id);
            templateRows += assertTemplateReadsMatchChecks(session, "ISSUE", issueRows, com.ekl.core.issue.IssueSummary::id);
        }
        assertThat(templateRows).isPositive();
        assertMissingLookupRowClosesListAndDetail(sessions);
        assertSearchFilterMatchesEvaluation();
    }

    /**
     * The base read template reads only what a single check allows: get returns a row only under a normal READ
     * grant (never through an emergency grant), and get and list read exactly the same rows.
     */
    private <T extends Record> int assertTemplateReadsMatchChecks(com.ekl.framework.session.SessionContext session,
                                                                   String type,
                                                                   com.ekl.framework.blo.BaseBlo<T> blo,
                                                                   java.util.function.Function<T, UUID> idOf) {
        var ids = jdbc.queryForList("""
                select p.resource_id from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                 where p.organization_id = ? and r.resource_type = ? order by p.resource_id
                """, UUID.class, session.organizationId(), type);
        var got = new java.util.HashSet<UUID>();
        for (var id : ids) {
            var read = authorization.check(session, id, type, "READ");
            var row = blo.get(session, id);
            if (row.isPresent()) {
                assertThat(read.allowed() && !read.emergency()).as("template get %s %s", type, id).isTrue();
                assertThat(idOf.apply(row.get())).isEqualTo(id);
                got.add(id);
            }
        }
        var listed = new java.util.HashSet<UUID>();
        String cursor = null;
        do {
            var page = blo.list(session, com.ekl.framework.dao.Query.all(), cursor, 7);
            page.items().forEach(row -> listed.add(idOf.apply(row)));
            cursor = page.nextCursor();
        } while (cursor != null);
        // Both ways: what a list shows a detail opens, and what a list does not show a detail does not open.
        assertThat(got).as("template list %s for %s", type, session.assignmentId()).isEqualTo(listed);
        return listed.size();
    }

    /**
     * A reference (dependency) whose lookup row is not computed yet: the list hides the document, and so do the
     * template detail and the single check every other detail uses. One rule for all of them.
     */
    private void assertMissingLookupRowClosesListAndDetail(List<com.ekl.framework.session.SessionContext> sessions) {
        for (var session : sessions) {
            var visible = new java.util.ArrayList<UUID>();
            String cursor = null;
            do {
                var page = documentRows.list(session, com.ekl.framework.dao.Query.all(), cursor, 50);
                page.items().forEach(row -> visible.add(row.id()));
                cursor = page.nextCursor();
            } while (cursor != null);
            // Sources: other documents or issues the same person reads.
            var sources = new java.util.ArrayList<>(visible);
            String issueCursor = null;
            do {
                var page = issueRows.list(session, com.ekl.framework.dao.Query.all(), issueCursor, 50);
                page.items().forEach(row -> sources.add(row.id()));
                issueCursor = page.nextCursor();
            } while (issueCursor != null);
            UUID document = null;
            UUID source = null;
            for (int i = 0; i < visible.size() && document == null; i++) {
                for (int j = 0; j < sources.size() && document == null; j++) {
                    if (visible.get(i).equals(sources.get(j))) continue;
                    // A pair with no reference yet in either direction.
                    var taken = jdbc.queryForObject("""
                            select count(*) from iam.resource_dependencies
                             where (resource_id = ? and depends_on_resource_id = ?)
                                or (resource_id = ? and depends_on_resource_id = ?)
                            """, Integer.class, visible.get(i), sources.get(j), sources.get(j), visible.get(i));
                    if (taken == 0) {
                        document = visible.get(i);
                        source = sources.get(j);
                    }
                }
            }
            if (document == null) continue;
            jdbc.update("insert into iam.resource_dependencies (resource_id, depends_on_resource_id, required_action)"
                    + " values (?, ?, 'READ')", document, source);
            try {
                var single = authorization.check(session, document, "DOCUMENT", "READ");
                assertThat(single.allowed()).as("single check without the lookup row (the case lists and details"
                        + " used to disagree on)").isFalse();
                assertThat(single.reasonCode()).isEqualTo("SOURCE_READ_REQUIRED");
                assertThat(documentRows.get(session, document)).as("detail without its lookup row").isEmpty();
                var listed = new java.util.HashSet<UUID>();
                String next = null;
                do {
                    var page = documentRows.list(session, com.ekl.framework.dao.Query.all(), next, 50);
                    page.items().forEach(row -> listed.add(row.id()));
                    next = page.nextCursor();
                } while (next != null);
                assertThat(listed).as("list without its lookup row").doesNotContain(document);
            } finally {
                jdbc.update("delete from iam.resource_dependencies where resource_id = ? and depends_on_resource_id = ?",
                        document, source);
            }
            assertThat(documentRows.get(session, document)).as("opens again once the reference is gone").isPresent();
            return;
        }
        throw new AssertionError("no session reads a document and another resource");
    }

    /**
     * The search filter (ACL id sets compared in SQL) allows exactly what per-resource evaluation allows, for every
     * active assignment and every resource in the database, and for the indexed candidates search starts from.
     */
    private void assertSearchFilterMatchesEvaluation() {
        var sessions = jdbc.query("""
                select a.organization_id, u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                 where a.status = 'ACTIVE'
                """, (rs, i) -> new com.ekl.framework.session.SessionContext(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), 0));
        for (var session : sessions) {
            var filter = authorization.searchFilter(session);
            var indexedExpected = new java.util.HashSet<UUID>();
            for (var type : List.of("DOCUMENT", "KNOWLEDGE_VERSION", "ISSUE", "FOLDER")) {
                var ids = jdbc.queryForList("""
                        select p.resource_id from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                         where p.organization_id = ? and r.resource_type = ? order by p.resource_id
                        """, UUID.class, session.organizationId(), type);
                var expected = authorization.searchableScopes(session, ids, type).stream()
                        .map(ResourceSearchScope::resourceId).collect(java.util.stream.Collectors.toSet());
                assertThat(new java.util.HashSet<>(documentQueries.permitted(filter, type)))
                        .as("search filter %s for %s", type, session.assignmentId()).isEqualTo(expected);
                if (!type.equals("ISSUE") && !type.equals("FOLDER")) {
                    indexedExpected.addAll(authorization.searchableScopes(session,
                            documentQueries.indexed(session.organizationId(), type), type).stream()
                            .map(ResourceSearchScope::resourceId).toList());
                }
            }
            assertThat(new java.util.HashSet<>(documentQueries.eligible(filter)))
                    .as("indexed candidates for %s", session.assignmentId()).isEqualTo(indexedExpected);
            // [S083] The assistant's follow_relation starts only from a resource this person can search.
            for (var resource : indexedExpected) {
                assertThat(documentQueries.eligibleRevisions(filter, resource)).as("readable %s", resource).isNotEmpty();
            }
            for (var resource : documentQueries.indexed(session.organizationId(), "DOCUMENT")) {
                if (!indexedExpected.contains(resource)) {
                    assertThat(documentQueries.eligibleRevisions(filter, resource)).as("unreadable %s", resource).isEmpty();
                }
            }
            assertThat(documentQueries.eligibleRevisions(filter, UUID.randomUUID())).isEmpty();
        }
    }
}
