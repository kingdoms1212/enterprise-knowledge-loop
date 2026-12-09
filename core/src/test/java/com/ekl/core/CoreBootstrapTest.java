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
package com.ekl.core;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.ekl.common.document.service.DocumentService;
import com.ekl.common.folder.service.FolderService;
import com.ekl.common.acl.ResourceReadScope;
import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.service.AclService;
import com.ekl.common.auth.service.AuthService;
import com.ekl.common.group.service.GroupService;
import com.ekl.common.support.service.IdempotencyService;
import com.ekl.common.user.service.UserService;
import com.ekl.core.audit.service.AuditService;
import com.ekl.core.ai.GenerationPort;
import com.ekl.core.issue.service.IssueService;
import com.ekl.core.distribution.service.DistributionService;
import com.ekl.core.distribution.service.DistributionDeliveryService;
import com.ekl.core.job.service.JobService;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.IssueKnowledgeDraftScheduler;
import com.ekl.core.job.service.DocumentParseJobService;
import com.ekl.core.job.service.DocumentIndexService;
import com.ekl.common.document.port.DocumentParsingPort.ParseStatus;
import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.document.port.DocumentParsingPort.ParsedSegment;
import com.ekl.core.knowledge.service.KnowledgeService;
import com.ekl.core.retrieval.service.RetrievalService;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = { "ekl.distribution.enabled=false", "ekl.voice.worker-enabled=false",
        "ekl.knowledge-draft.enabled=false", "ekl.knowledge-candidates.enabled=false",
        "ekl.no-reader.enabled=false", "ekl.policy-graph-check.enabled=false" })
@Import({CoreBootstrapTest.TransactionProbeService.class, CoreBootstrapTest.DummyGenerationConfiguration.class})
class CoreBootstrapTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final String SMOKE_DATABASE = "ekl_sql_smoke";

    @TempDir
    private static Path blobRoot;

    @Container
    private static final GenericContainer<?> DATABASE = new GenericContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.1-pg16"))
            .withExposedPorts(5432)
            .withEnv("POSTGRES_DB", "ekl")
            .withEnv("POSTGRES_PASSWORD", "test-admin")
            .withEnv("EKL_DB_OWNER_PASSWORD", "test-owner")
            .withEnv("EKL_DB_APP_PASSWORD", "test-app")
            .withCopyFileToContainer(MountableFile.forHostPath(ROOT.resolve("infra/db/init-ekl.sh")),
                    "/docker-entrypoint-initdb.d/10-ekl.sh");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> jdbcUrl("ekl"));
        registry.add("spring.datasource.username", () -> "ekl_app");
        registry.add("spring.datasource.password", () -> "test-app");
        registry.add("spring.flyway.user", () -> "ekl_owner");
        registry.add("spring.flyway.password", () -> "test-owner");
        registry.add("ekl.blob-root", () -> blobRoot.toString());
        registry.add("ekl.gate.lock-timeout", () -> "1s");
    }

    private static String jdbcUrl(String database) {
        return "jdbc:postgresql://%s:%d/%s".formatted(DATABASE.getHost(), DATABASE.getMappedPort(5432), database);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionProbeService transactionProbe;

    @Autowired
    private DocumentService documents;

    @Autowired
    private FolderService folders;

    @Autowired
    private AclService policies;

    @Autowired
    private AuthService auth;

    @Autowired
    private GroupService groups;

    @Autowired
    private IdempotencyService idempotency;

    @Autowired
    private UserService users;

    @Autowired
    private AuditService audit;

    @Autowired
    private IssueService cases;

    @Autowired
    private DistributionService distributions;

    @Autowired
    private DistributionDeliveryService distributionDelivery;

    @Autowired
    private JobService jobs;

    @Autowired
    private DocumentParseJobService parseJobs;

    @Autowired
    private DocumentIndexService indexJobs;

    @Autowired
    private KnowledgeService knowledge;

    @Autowired
    private RetrievalService retrieval;


    @Autowired
    private com.ekl.core.issue.service.IssueIntakeJobService voiceJobs;

    @Autowired
    private com.ekl.core.knowledge.service.IssueKnowledgeService caseDrafts;

    @Autowired
    private com.ekl.core.knowledge.service.KnowledgeFollowUpService followUps;

    @Autowired
    private com.ekl.common.acl.service.NoReaderService noReaders;

    @Autowired
    private PasswordEncoder passwords;

    @LocalServerPort
    private int port;

    @Test
    void migrationsProvisionTheSchemaAndTheAppUsesItsOwnRole() throws Exception {
        var history = DATABASE.execInContainer("psql", "-U", "postgres", "-d", "ekl", "-Atc",
                "select version from public.flyway_schema_history where success order by installed_rank");
        assertThat(history.getExitCode()).as(history.getStderr()).isZero();
        assertThat(history.getStdout().lines().toList()).containsExactlyElementsOf(
                java.util.stream.IntStream.rangeClosed(1, 34).mapToObj(Integer::toString).toList());
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("ekl_app");
        assertThat(jdbc.queryForObject("select has_schema_privilege(current_user, 'iam', 'CREATE')",
                Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from pg_extension where extname = 'vector'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void restoredSqlSmokeTestsPass() throws Exception {
        // Scripts up to V28 check the VOC/Case schema they were written for; V29 (issue model, ADR18) has its own.
        var legacy = smokeDatabase(SMOKE_DATABASE, "28");
        var current = smokeDatabase(SMOKE_DATABASE + "_current", null);
        List<Path> scripts;
        try (var files = Files.list(ROOT.resolve("db"))) {
            scripts = files.filter(path -> path.getFileName().toString().matches("smoke_test(_v\\d+)?\\.sql"))
                    .sorted().toList();
        }
        assertThat(scripts).hasSize(13);
        for (var script : scripts) {
            var name = script.getFileName().toString();
            var database = name.matches("smoke_test_v(29|[3-9]\\d)\\.sql") ? current : legacy;
            var containerPath = "/tmp/" + script.getFileName();
            DATABASE.copyFileToContainer(MountableFile.forHostPath(script), containerPath);
            var result = DATABASE.execInContainer("psql", "-X", "-U", "postgres", "-d", database,
                    "-v", "ON_ERROR_STOP=1", "-Atf", containerPath);
            assertThat(result.getExitCode()).as("%s: %s", script.getFileName(), result.getStderr()).isZero();
            assertThat(result.getStdout()).as(script.getFileName().toString()).contains("PASS|")
                    .doesNotContain("\nFAIL|");
        }
    }

    private static String smokeDatabase(String name, String target) throws Exception {
        var created = DATABASE.execInContainer("createdb", "-U", "postgres", "-O", "ekl_owner", name);
        assertThat(created.getExitCode()).as(created.getStderr()).isZero();
        var vector = DATABASE.execInContainer("psql", "-U", "postgres", "-d", name,
                "-c", "create extension vector with schema public");
        assertThat(vector.getExitCode()).as(vector.getStderr()).isZero();
        var flyway = Flyway.configure().dataSource(jdbcUrl(name), "ekl_owner", "test-owner");
        if (target != null) flyway.target(target);
        flyway.load().migrate();
        return name;
    }

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    private org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private com.ekl.common.acl.service.AuthorizationService authorization;

    /** Batch evaluation of searchable and readable resources decides exactly like single checks (review P2-7). */
    @Test
    void batchAuthorizationMatchesSingleChecks() {
        var sessions = jdbc.query("""
                select a.organization_id, u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                 where a.status = 'ACTIVE'
                """, (rs, i) -> new com.ekl.common.auth.SessionContext(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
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
        assertSearchFilterMatchesEvaluation();
    }

    @Autowired
    private com.ekl.core.retrieval.dao.DocumentQueryDao documentQueries;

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
                """, (rs, i) -> new com.ekl.common.auth.SessionContext(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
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
        }
    }

    /** Every API handler declares its access rule; only sign-in routes are public (review P3-5, D0-6). */
    @Test
    void everyApiHandlerDeclaresItsAccessRule() {
        var publicRoutes = java.util.Set.of("GET /api/v1/authentication/providers", "GET /api/v1/authentication/csrf",
                "POST /api/v1/sessions");
        var missing = new java.util.ArrayList<String>();
        var open = new java.util.ArrayList<String>();
        handlerMapping.getHandlerMethods().forEach((info, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("com.ekl")) return;
            var rule = java.util.Optional.ofNullable(handler.getMethodAnnotation(
                            org.springframework.security.access.prepost.PreAuthorize.class))
                    .or(() -> java.util.Optional.ofNullable(handler.getBeanType().getAnnotation(
                            org.springframework.security.access.prepost.PreAuthorize.class)))
                    .map(org.springframework.security.access.prepost.PreAuthorize::value).orElse(null);
            for (var method : info.getMethodsCondition().getMethods()) {
                for (var path : info.getPatternValues()) {
                    var route = method.name() + " " + path;
                    if (rule == null) missing.add(route);
                    else if ("permitAll()".equals(rule) && !publicRoutes.contains(route)) open.add(route);
                }
            }
        });
        assertThat(missing).as("handlers without @PreAuthorize").isEmpty();
        assertThat(open).as("public handlers outside sign-in").isEmpty();
        assertThat(handlerMapping.getHandlerMethods().size()).isGreaterThan(50);
    }

    @Test
    void healthIsAvailableAndBusinessRoutesAreClosedByDefault() throws Exception {
        var client = HttpClient.newHttpClient();
        var health = client.send(request("/actuator/health"), HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"status\":\"UP\"");

        var documents = client.send(request("/api/v1/documents"), HttpResponse.BodyHandlers.ofString());
        assertThat(documents.statusCode()).isEqualTo(401);
    }

    @Test
    void serviceAopRollsBackCheckedExceptionsAndSupportsReadOnlyQueries() {
        assertThat(transactionProbe.databaseReadOnlyMode()).isEqualTo("on");

        assertThatThrownBy(transactionProbe::writeThenFail).isExactlyInstanceOf(ProbeFailure.class);

        assertThat(jdbc.queryForObject("""
                select count(*) from ops.scheduled_locks where name = 'transaction-probe'
                """, Integer.class)).isZero();
    }

    @Test
    @Sql("/document-library.sql")
    @Transactional
    void readsDocumentsAndFoldersThroughTheirServiceInterfaces() {
        var organizationId = fixtureId(1);
        var departmentId = fixtureId(2);
        var aclId = fixtureId(4);
        var folderId = fixtureId(5);
        var documentId = fixtureId(6);
        var documentScope = new ResourceReadScope(organizationId, documentId, aclId, 1);
        var folderScope = new ResourceReadScope(organizationId, folderId, aclId, 1);

        assertThat(AopUtils.isAopProxy(documents)).isTrue();
        assertThat(AopUtils.isAopProxy(folders)).isTrue();
        assertThat(documents.findReadable(documentId, documentScope)).hasValueSatisfying(document -> {
            assertThat(document.title()).isEqualTo("Search runbook");
            assertThat(document.folderId()).isEqualTo(folderId);
            assertThat(document.currentVersionId()).isEqualTo(fixtureId(7));
            assertThat(document.versionNumber()).isEqualTo(1);
            assertThat(document.parseStatus()).isEqualTo("PARSED");
        });
        assertThat(folders.findReadable(folderId, folderScope)).hasValueSatisfying(folder -> {
            assertThat(folder.name()).isEqualTo("Runbooks");
            assertThat(folder.ownerDepartmentId()).isEqualTo(departmentId);
        });

        assertThat(documents.findReadable(documentId, null)).isEmpty();
        assertThat(documents.findReadable(documentId, folderScope)).isEmpty();
        assertThat(folders.findReadable(folderId,
                new ResourceReadScope(fixtureId(99), folderId, aclId, 1))).isEmpty();
        jdbc.update("update iam.resource_policies set policy_revision = 2 where resource_id = ?", documentId);
        assertThat(documents.findReadable(documentId, documentScope)).isEmpty();
        jdbc.update("update intake.document_folders set archived_at = now(), archived_by = ? where id = ?",
                fixtureId(3), folderId);
        assertThat(folders.findReadable(folderId, folderScope)).isEmpty();
    }

    @Test
    @Sql({"/document-library.sql", "/core-layer-fixtures.sql"})
    @Transactional
    void queriesCommonAndEklPackagesThroughTheirServiceInterfaces() {
        var organizationId = fixtureId(1);
        var accountId = fixtureId(3);
        var documentId = fixtureId(6);

        assertThat(users.findActiveUser(organizationId, accountId)).hasValueSatisfying(user ->
                assertThat(user.displayName()).isEqualTo("Test user"));
        assertThat(users.findActiveUser(fixtureId(99), accountId)).isEmpty();
        assertThat(auth.findActiveAssignments(organizationId, accountId))
                .extracting(assignment -> assignment.id())
                .containsExactly(fixtureId(9), fixtureId(10));
        assertThat(groups.findActiveGroups(organizationId, fixtureId(9)))
                .extracting(group -> group.id())
                .containsExactly(fixtureId(11));
        assertThat(groups.findActiveGroups(organizationId, fixtureId(10))).isEmpty();

        assertThat(policies.findReadable(documentId, readScope(6))).hasValueSatisfying(policy ->
                assertThat(policy.classificationLevel()).isEqualTo(1));
        assertThat(policies.findReadable(documentId, readScope(5))).isEmpty();
        assertThat(cases.findReadable(fixtureId(13), readScope(13))).hasValueSatisfying(issue ->
                assertThat(issue.state()).isEqualTo("RECEIVED"));
        assertThat(cases.findReadable(fixtureId(14), readScope(14))).hasValueSatisfying(caseSummary ->
                assertThat(caseSummary.state()).isEqualTo("OPEN"));
        assertThat(knowledge.findReadable(fixtureId(16), readScope(16))).hasValueSatisfying(version ->
                assertThat(version.state()).isEqualTo("DRAFT"));
        assertThat(distributions.findReadable(fixtureId(16), readScope(16))).hasValueSatisfying(distribution ->
                assertThat(distribution.state()).isEqualTo("PLANNED"));
        assertThat(cases.findReadable(fixtureId(13), null)).isEmpty();
        assertThat(cases.findReadable(fixtureId(14), readScope(13))).isEmpty();

        var hash = jdbc.queryForObject("select sha256('library-request')", byte[].class);
        assertThat(idempotency.findMatchingResponseStatus(accountId, "POST /documents", "library-test-key", hash))
                .contains(202);
        assertThat(idempotency.findMatchingResponseStatus(accountId, "POST /documents", "library-test-key",
                new byte[] {1})).isEmpty();
        assertThat(jobs.findOutboxJob(documentId, fixtureId(18))).hasValueSatisfying(job ->
                assertThat(job.eventType()).isEqualTo("IndexRequested"));
        assertThat(jobs.findOutboxJob(fixtureId(99), fixtureId(18))).isEmpty();
        var occurredAt = OffsetDateTime.parse("2026-01-04T10:00:00Z");
        assertThat(audit.findEvent(organizationId, fixtureId(19), occurredAt)).hasValueSatisfying(event ->
                assertThat(event.decision()).isEqualTo("ALLOW"));
        assertThat(audit.findEvent(fixtureId(99), fixtureId(19), occurredAt)).isEmpty();

        var searchScope = new ResourceSearchScope(organizationId, documentId, fixtureId(4), 1);
        assertThat(retrieval.searchKeywords(searchScope, "runbook", 10)).isEmpty();
        jdbc.update("""
                update intake.document_versions set publish_state = 'PUBLISHED', published_by = ?, published_at = now()
                where id = ?
                """, accountId, fixtureId(7));
        jdbc.update("""
                update intake.documents set published_version_id = ?, active_index_revision_id = ? where id = ?
                """, fixtureId(7), fixtureId(28), documentId);
        assertThat(retrieval.searchKeywords(searchScope, "runbook", 10)).singleElement().satisfies(hit -> {
            assertThat(hit.chunkId()).isEqualTo(fixtureId(29));
            assertThat(hit.versionId()).isEqualTo(fixtureId(7));
            assertThat(hit.sourceLocator()).isEqualTo("{\"page\": 3}");
        });
        assertThat(retrieval.searchKeywords(new ResourceSearchScope(organizationId, documentId, fixtureId(4), 2),
                "runbook", 10)).isEmpty();
        assertThat(retrieval.searchKeywords(searchScope, " ", 10)).isEmpty();
    }

    @Test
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
            exerciseLoginThrottle(client, organizationId);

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
            assertThat(jdbc.queryForObject("select assignment_id from iam.session_contexts where account_id = ?",
                    UUID.class, accountId)).isEqualTo(loginFixtureId(42));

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
            assertThat(authRequest(client, "GET", documentPath, null, authenticatedCookie, null)
                    .statusCode()).isEqualTo(404);
            var restricted = authRequest(client, "GET", "/api/v1/documents?view=RECENT", null, authenticatedCookie, null);
            assertThat(restricted.statusCode()).isEqualTo(200);
            assertThat(JSON.readTree(restricted.body()).get("items").size()).isZero();
            assertThat(jdbc.queryForObject("""
                    select count(*) from audit.audit_events where actor_id = ? and target_resource_id = ?
                    and decision = 'DENY' and reason_code = 'SOURCE_READ_REQUIRED'
                    """, Integer.class, accountId, documentId)).isEqualTo(1);

            exerciseNoReader(client, authenticatedCookie, authenticatedCsrf, documentId);
            exerciseWriteFlows(client, authenticatedCookie, authenticatedCsrf);
            exerciseSuccession(client, authenticatedCookie, authenticatedCsrf);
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
            assertThat(jdbc.queryForObject("select count(*) from iam.session_contexts where account_id = ?",
                    Integer.class, accountId)).isZero();

            var secondCsrf = csrf(client, null);
            var autoSelected = authRequest(client, "POST", "/api/v1/sessions", loginJson.replace("00042", "00043"),
                    secondCsrf.cookie(), secondCsrf);
            assertThat(autoSelected.statusCode()).as(autoSelected.body()).isEqualTo(200);
            assertThat(JSON.readTree(autoSelected.body()).get("assignmentId").asString())
                    .isEqualTo(loginFixtureId(43).toString());
            var secondCookie = cookie(autoSelected);
            assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null,
                    secondCookie, csrf(client, secondCookie)).statusCode()).isEqualTo(204);
            assertThat(jdbc.queryForObject("select count(*) from iam.session_contexts where account_id = ?",
                    Integer.class, loginFixtureId(22))).isZero();

            assertThat(documents.findReadable(loginFixtureId(1), null)).isEmpty();
            assertThat(logs.messages).anyMatch(line -> line.contains("method=authenticate outcome=SUCCESS")
                    && line.contains("duration_ms="));
            assertThat(logs.messages).anyMatch(line -> line.contains("method=authenticate outcome=FAILURE")
                    && line.contains("error_type=ResponseStatusException"));
            assertThat(logs.messages).anyMatch(line ->
                    line.contains("service=DocumentServiceImpl method=findReadable outcome=SUCCESS"));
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
        var published = keyedRequest(client, publish, versionOne, cookie, token, "publish-1");
        assertThat(published.statusCode()).as(published.body()).isEqualTo(202);
        assertThat(keyedRequest(client, publish, versionOne, cookie, token, "publish-1").body())
                .isEqualTo(published.body());
        exerciseDocumentQuery(client, cookie, token, document, folder, version, actor);
        exerciseKnowledgeAndDistribution(client, cookie, token, version, department, actor);
        exercisePipelineAndPolicy(client, cookie, token, document, folder, version);
        exerciseEmergencyAccess(client, cookie, token, document);
        exerciseVoiceAndCase(client, cookie, token, document, version);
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
        exercisePublisherAssignment(client, document, versionsPath + "/" + nextVersion + "/unpublish");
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

    }

    /** The uploader's other assignment can read the document but must not publish or withdraw it. */
    private void exercisePublisherAssignment(HttpClient client, UUID document, String unpublish) throws Exception {
        var original = jdbc.queryForObject("select acl_id from iam.resource_policies where resource_id = ?", UUID.class,
                document);
        var widened = jdbc.queryForObject("""
                insert into iam.acls (organization_id, canonical_hash, canonical_json, policy_version, created_by)
                values (?, sha256('publisher assignment test'), '{}', 1, ?) returning id
                """, UUID.class, loginFixtureId(1), loginFixtureId(21));
        jdbc.update("""
                insert into iam.aces (acl_id, principal_id, action, effect, valid_from, created_by)
                select ?, principal_id, action, effect, valid_from, created_by from iam.aces where acl_id = ?
                union all
                select ?, p.id, 'READ', 'ALLOW', now() - interval '1 second', ? from iam.principals p where p.department_id = ?
                """, widened, original, widened, loginFixtureId(21), loginFixtureId(3));
        jdbc.update("update iam.resource_policies set acl_id = ? where resource_id = ?", widened, document);
        var binding = UUID.randomUUID();
        jdbc.update("insert into iam.role_bindings (id, assignment_id, role_id) values (?, ?, ?)",
                binding, loginFixtureId(42), loginFixtureId(51));
        try {
            var other = signInTestUser(client, "00042", "test-only-credential-canary");
            var otherToken = csrf(client, other);
            var revision = JSON.readTree(authRequest(client, "GET", "/api/v1/me", null, other, null).body())
                    .get("contextRevision").asLong();
            assertThat(authRequest(client, "PUT", "/api/v1/sessions/current/assignment", """
                    {"assignment_id":"%s","expected_revision":%d}
                    """.formatted(loginFixtureId(42), revision), other, otherToken).statusCode()).isEqualTo(200);
            assertThat(authRequest(client, "GET", "/api/v1/documents/" + document, null, other, null).statusCode())
                    .isEqualTo(200);
            var refused = authRequest(client, "POST", unpublish, "{\"expected_version\":4}", other, otherToken);
            assertThat(refused.statusCode()).as(refused.body()).isEqualTo(403);
            assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, other, otherToken).statusCode())
                    .isEqualTo(204);
        } finally {
            jdbc.update("update iam.role_bindings set status = 'REVOKED' where id = ?", binding);
            jdbc.update("update iam.resource_policies set acl_id = ? where resource_id = ?", original, document);
        }
    }

    private void exercisePipelineAndPolicy(HttpClient client, String cookie, Csrf token, UUID document,
                                           UUID folder, UUID publishedVersion) throws Exception {
        var aclPath = "/api/v1/document-folders/" + folder + "/policy-rules";
        var current = JSON.readTree(authRequest(client, "GET", aclPath, null, cookie, null).body());
        var principal = jdbc.queryForObject("select id from iam.principals where department_id = ?", UUID.class, loginFixtureId(2));
        var edit = """
                {"add":[{"principalId":"%s","action":"SEARCH","effect":"ALLOW"}]}
                """.formatted(principal);
        var preview = authRequest(client, "POST", aclPath + "/preview", edit, cookie, token);
        assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
        var plan = JSON.readTree(preview.body());
        assertThat(plan.get("direction").asString()).isEqualTo("EXPAND");
        var apply = """
                {"edit":%s,"reason":"Restore document search","preview_hash":"%s","expected_version":%d}
                """.formatted(edit, plan.get("hash").asString(), current.get("version").asLong());
        var proposed = authRequest(client, "POST", aclPath + "/changes", apply, cookie, token);
        assertThat(proposed.statusCode()).as(proposed.body()).isEqualTo(202);
        var decisionPath = "/api/v1/policy-change-requests/" + JSON.readTree(proposed.body()).get("requestId").asString() + "/decision";
        var decision = "{\"decision\":\"APPROVE\",\"reason\":\"Reviewed scope\",\"expected_version\":0}";
        assertThat(authRequest(client, "POST", decisionPath, decision, cookie, token).statusCode()).isEqualTo(403);
        var reviewer = signInTestUser(client, "00081", "synthetic-reviewer-password");
        var approved = authRequest(client, "POST", decisionPath, decision, reviewer, csrf(client, reviewer));
        assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        assertThat(JSON.readTree(approved.body()).get("state").asString()).isEqualTo("APPLIED");

        var org = loginFixtureId(1);
        var actor = loginFixtureId(21);
        var oldPipeline = loginFixtureId(67);
        var model = UUID.randomUUID();
        var pipeline = UUID.randomUUID();
        jdbc.update("""
                insert into ops.model_versions (id, role, name, local_path, checksum, runtime, embedding_dim)
                values (?, 'EMBEDDING','Dummy integration fixture','fixture:/dummy','dummy-fixture','ekl-dummy-hash-v1',32)
                """, model);
        jdbc.update("""
                insert into ops.pipeline_versions (id, code, parser_config, chunk_config, embedding_model_id,
                    generation_model_id, prompt_id, index_namespace, config_hash)
                values (?, 'dummy-hybrid-test', '{}', '{}', ?, ?, 'command-test', 'dummy-hybrid-test',
                        sha256('dummy-hybrid-test'))
                """, pipeline, model, loginFixtureId(66));
        // Release gate (S054): evaluate the candidate on its own index, built next to the active one, then switch with
        // that run. Before the candidate index exists the same set fails (nothing covered, nothing found).
        var loaded = authRequest(client, "POST", "/api/v1/eval-sets", """
                {"task":"ACL_LEAK","split":"HOLDOUT","version":7,"items":[
                  {"group":"gate-owner","question":"contents canary","subject":"00042","expected":["Write test document"]},
                  {"group":"gate-other","question":"contents canary","subject":"00081"}]}
                """, cookie, token);
        assertThat(loaded.statusCode()).as(loaded.body()).isEqualTo(200);
        var gateSet = JSON.readTree(loaded.body()).get("eval_set_id").asString();
        assertThat(authRequest(client, "POST", "/api/v1/eval-sets", """
                {"task":"ACL_LEAK","split":"HOLDOUT","version":8,"items":[
                  {"group":"gate-owner","question":"q","subject":"00042","expected":["No such title"]}]}
                """, cookie, token).statusCode()).isEqualTo(400);
        var runPath = "/api/v1/pipelines/" + pipeline + "/eval-runs";
        var runBody = "{\"eval_set_id\":\"" + gateSet + "\"}";
        var notReady = authRequest(client, "POST", runPath, runBody, cookie, token);
        assertThat(notReady.statusCode()).as(notReady.body()).isEqualTo(200);
        assertThat(JSON.readTree(notReady.body()).get("verdict").asString()).as(notReady.body()).isEqualTo("FAIL");
        var prepared = keyedRequest(client, "/api/v1/pipelines/" + pipeline + "/candidate-index", "{}", cookie, token,
                "prepare-candidate");
        assertThat(prepared.statusCode()).as(prepared.body()).isEqualTo(202);
        assertThat(keyedRequest(client, "/api/v1/pipelines/" + oldPipeline + "/candidate-index", "{}", cookie, token,
                "prepare-active").statusCode()).isEqualTo(409);
        for (var job = indexJobs.claim("CandidateDocumentIndex"); job.isPresent(); job = indexJobs.claim("CandidateDocumentIndex")) {
            indexJobs.handle(job.get(), "CandidateDocumentIndex");
        }
        for (var job = indexJobs.claimKnowledge("CandidateKnowledgeIndex"); job.isPresent();
             job = indexJobs.claimKnowledge("CandidateKnowledgeIndex")) {
            indexJobs.handleKnowledge(job.get(), "CandidateKnowledgeIndex");
        }
        var activeRevision = "select i.pipeline_version_id from intake.documents d"
                + " join knowledge.index_revisions i on i.id = d.active_index_revision_id where d.id = ?";
        assertThat(jdbc.queryForObject(activeRevision, UUID.class, document)).isEqualTo(oldPipeline);
        var candidateRevision = jdbc.queryForObject("""
                select id from knowledge.index_revisions where document_id = ? and pipeline_version_id = ? and superseded_at is null
                """, UUID.class, document, pipeline);
        var gate = authRequest(client, "POST", runPath, runBody, cookie, token);
        assertThat(gate.statusCode()).as(gate.body()).isEqualTo(200);
        var gateResult = JSON.readTree(gate.body());
        assertThat(gateResult.get("verdict").asString()).as(gate.body()).isEqualTo("PASS");
        assertThat(gateResult.get("leaks").asInt()).isZero();
        assertThat(gateResult.get("securityPassed").asBoolean()).isTrue();
        var evaluation = UUID.fromString(gateResult.get("id").asString());
        // A source the set marks as forbidden for the question counts as a leak even when retrieval is otherwise right.
        var leakSet = JSON.readTree(authRequest(client, "POST", "/api/v1/eval-sets", """
                {"task":"ACL_LEAK","split":"HOLDOUT","version":9,"items":[
                  {"group":"gate-leak","question":"contents canary","subject":"00042","forbidden":["Write test document"]}]}
                """, cookie, token).body()).get("eval_set_id").asString();
        var leaked = JSON.readTree(authRequest(client, "POST", runPath, "{\"eval_set_id\":\"" + leakSet + "\"}", cookie, token).body());
        assertThat(leaked.get("verdict").asString()).isEqualTo("FAIL");
        assertThat(leaked.get("leaks").asInt()).isEqualTo(1);
        exerciseFeedbackPromotion(client, cookie, token, reviewer, runPath);
        var activation = "/api/v1/pipelines/" + pipeline + "/activate";
        var activationBody = """
                {"gate_eval_run_id":"%s","reason":"Switch to dummy integration pipeline","expected_active_version":"%s"}
                """;
        assertThat(keyedRequest(client, activation, activationBody.formatted(JSON.readTree(notReady.body()).get("id").asString(),
                oldPipeline), cookie, token, "switch-failed-gate").statusCode()).isEqualTo(409);
        var switched = keyedRequest(client, activation, activationBody.formatted(evaluation, oldPipeline),
                cookie, token, "switch-pipeline");
        assertThat(switched.statusCode()).as(switched.body()).isEqualTo(200);
        assertThat(keyedRequest(client, activation, activationBody.formatted(evaluation, oldPipeline),
                cookie, token, "switch-pipeline").body()).isEqualTo(switched.body());
        var duringSwitch = authRequest(client, "POST", "/api/v1/rag/queries",
                "{\"question\":\"contents canary\",\"top_k\":1}", cookie, token);
        assertThat(duringSwitch.statusCode()).as(duringSwitch.body()).isEqualTo(200);
        assertThat(JSON.readTree(duringSwitch.body()).get("status").asString()).as(duringSwitch.body()).isEqualTo("ANSWERED");
        assertThat(duringSwitch.body()).contains(publishedVersion.toString());

        // The evaluated candidate index became active at once: no reindex job for this document.
        assertThat(jdbc.queryForObject("select active_index_revision_id from intake.documents where id = ?", UUID.class, document))
                .isEqualTo(candidateRevision);
        assertThat(jdbc.queryForObject("""
                select count(*) from ops.outbox where aggregate_id = ? and event_type = 'PipelineDocumentReindex'
                """, Integer.class, document)).isZero();
        for (var job = indexJobs.claim("PipelineDocumentReindex"); job.isPresent(); job = indexJobs.claim("PipelineDocumentReindex")) {
            indexJobs.handle(job.get(), "PipelineDocumentReindex");
        }
        assertThat(jdbc.queryForObject("""
                select count(*) from knowledge.chunk_embeddings e
                 join knowledge.chunks c on c.id = e.chunk_id
                 join intake.documents d on d.active_index_revision_id = c.index_revision_id
                 where d.id = ? and e.embedding_model_version_id = ?
                """, Integer.class, document, model)).isPositive();
        var hybrid = authRequest(client, "POST", "/api/v1/rag/queries",
                "{\"question\":\"contents canary nowhere\",\"top_k\":1}", cookie, token);
        assertThat(hybrid.statusCode()).as(hybrid.body()).isEqualTo(200);
        assertThat(JSON.readTree(hybrid.body()).get("degraded").asBoolean()).isFalse();
        assertThat(hybrid.body()).contains(publishedVersion.toString());
        // Search trace: stages, positions and text for a viewer who can read the source, and an audit event per view.
        var hybridId = JSON.readTree(hybrid.body()).get("request_id").asString();
        var traces = authRequest(client, "GET", "/api/v1/rag-requests?limit=5", null, cookie, null);
        assertThat(traces.statusCode()).as(traces.body()).isEqualTo(200);
        assertThat(traces.body()).contains(hybridId);
        var trace = authRequest(client, "GET", "/api/v1/rag-requests/" + hybridId, null, cookie, null);
        assertThat(trace.statusCode()).as(trace.body()).isEqualTo(200);
        var traced = JSON.readTree(trace.body());
        assertThat(traced.get("summary").get("config").asString()).isEqualTo("HYBRID_RULE");
        assertThat(traced.get("filterAclCount").asInt()).isPositive();
        assertThat(traced.get("stageMs").has("search")).isTrue();
        var firstRetrieved = traced.get("sources").get(0);
        assertThat(firstRetrieved.get("stage").asString()).isEqualTo("RETRIEVED");
        assertThat(firstRetrieved.get("readable").asBoolean()).isTrue();
        assertThat(firstRetrieved.get("vectorRank").isNull()).isFalse();
        assertThat(trace.body()).contains("Document contents canary");
        assertThat(authRequest(client, "GET", "/api/v1/rag-requests?status=UNKNOWN", null, cookie, null).statusCode())
                .isEqualTo(400);
        jdbc.update("update iam.resource_policies set blocked = true, blocked_reason = 'Vector access test' where resource_id = ?",
                document);
        try {
            var denied = authRequest(client, "POST", "/api/v1/rag/queries",
                    "{\"question\":\"contents canary nowhere\",\"top_k\":1}", cookie, token);
            assertThat(denied.statusCode()).as(denied.body()).isEqualTo(200);
            assertThat(denied.body()).doesNotContain(publishedVersion.toString(), "Document contents canary");
            // The same trace no longer shows the text once the viewer cannot read the document.
            var hidden = authRequest(client, "GET", "/api/v1/rag-requests/" + hybridId, null, cookie, null);
            assertThat(hidden.statusCode()).as(hidden.body()).isEqualTo(200);
            assertThat(hidden.body()).doesNotContain("Document contents canary");
            assertThat(JSON.readTree(hidden.body()).get("sources").get(0).get("readable").asBoolean()).isFalse();
            assertThat(jdbc.queryForObject("""
                    select count(*) from audit.audit_events where action = 'RAG_TRACE_VIEW' and target_resource_id = ?
                    """, Integer.class, UUID.fromString(hybridId))).isEqualTo(2);
        } finally {
            jdbc.update("update iam.resource_policies set blocked = false, blocked_reason = null where resource_id = ?", document);
        }

        var job = indexJobs.claimKnowledge("KnowledgeIndexRequested").orElseThrow();
        indexJobs.handleKnowledge(job, "KnowledgeIndexRequested");
        var knowledge = authRequest(client, "POST", "/api/v1/rag/queries",
                "{\"question\":\"Reviewed summary\",\"top_k\":1}", cookie, token);
        assertThat(knowledge.statusCode()).as(knowledge.body()).isEqualTo(200);
        assertThat(JSON.readTree(knowledge.body()).get("sources").get(0)
                .get("knowledge_version_id").asString()).isEqualTo(job.version().toString());
        assertThat(authRequest(client, "GET", "/api/v1/pipelines", null, cookie, null).body())
                .contains(pipeline.toString(), evaluation.toString(), "ACTIVATE");

        var rollback = keyedRequest(client, "/api/v1/pipelines/" + oldPipeline + "/rollback", """
                {"reason":"Regression check","expected_active_version":"%s"}
                """.formatted(pipeline), cookie, token, "rollback-pipeline");
        assertThat(rollback.statusCode()).as(rollback.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select pipeline_version_id from ops.active_pipeline where organization_id = ?", UUID.class, org))
                .isEqualTo(oldPipeline);
        // Rolling back adopts the previous pipeline's revision, which still matches the document and its policy.
        assertThat(jdbc.queryForObject(activeRevision, UUID.class, document)).isEqualTo(oldPipeline);
        for (var reindex = indexJobs.claim("PipelineDocumentReindex"); reindex.isPresent(); reindex = indexJobs.claim("PipelineDocumentReindex")) {
            indexJobs.handle(reindex.get(), "PipelineDocumentReindex");
        }
        assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, reviewer, csrf(client, reviewer))
                .statusCode()).isEqualTo(204);
    }

    private void exerciseSuccession(HttpClient client, String cookie, Csrf token) throws Exception {
        var org = loginFixtureId(1);
        var successor = loginFixtureId(2);
        var source = UUID.randomUUID();
        var person = UUID.randomUUID();
        var account = UUID.randomUUID();
        var employment = UUID.randomUUID();
        var assignment = UUID.randomUUID();
        var folder = UUID.randomUUID();
        var voice = UUID.randomUUID();
        jdbc.update("insert into iam.departments (id, organization_id, name) values (?, ?, 'Discontinued team')", source, org);
        jdbc.update("insert into iam.persons (id, display_name) values (?, 'Former owner reviewer')", person);
        jdbc.update("insert into iam.users (id, organization_id, login, display_name, person_id) values (?, ?, '00092', 'Former owner', ?)",
                account, org, person);
        jdbc.update("insert into iam.employments (id, person_id, organization_id, employee_no, clearance_level) values (?, ?, ?, '00092', 3)",
                employment, person, org);
        jdbc.update("insert into iam.assignments (id, employment_id, organization_id, department_id, assignment_type) values (?, ?, ?, ?, 'PRIMARY')",
                assignment, employment, org, source);
        jdbc.update("insert into iam.role_bindings (assignment_id, role_id) values (?, ?)", assignment, loginFixtureId(51));
        jdbc.update("insert into iam.account_credentials (account_id, credential_type, password_hash) values (?, 'LOCAL_PASSWORD', ?)",
                account, passwords.encode("synthetic-former-owner"));
        jdbc.update("insert into iam.secured_resources (id, organization_id, resource_type, owner_id) values (?, ?, 'FOLDER', ?), (?, ?, 'ISSUE', ?)",
                folder, org, account, voice, org, account);
        jdbc.update("insert into intake.document_folders (id, organization_id, owner_department_id, name, created_by) values (?, ?, ?, 'Unshared folder', ?)",
                folder, org, source, account);
        jdbc.update("""
                insert into iam.resource_policies (resource_id, organization_id, owner_department_id, acl_id,
                    classification_level, sharing_scope, department_scope_mode, customer_scope_mode, project_scope_mode,
                    effective_policy_hash)
                values (?, ?, ?, ?, 1, 'DEPARTMENT', 'NOT_APPLICABLE', 'NOT_APPLICABLE', 'NOT_APPLICABLE', sha256('folder')),
                       (?, ?, ?, ?, 3, 'DEPARTMENT', 'NOT_APPLICABLE', 'NOT_APPLICABLE', 'NOT_APPLICABLE', sha256('voice'))
                """, folder, org, source, loginFixtureId(53), voice, org, source, loginFixtureId(53));
        // A folder whose rule names the abolished department: the rule moves to the successor on apply.
        var sourcePrincipal = UUID.randomUUID();
        var sourceAcl = UUID.randomUUID();
        var handedFolder = UUID.randomUUID();
        jdbc.update("insert into iam.principals (id, organization_id, kind, department_id) values (?, ?, 'DEPARTMENT', ?)",
                sourcePrincipal, org, source);
        jdbc.update("""
                insert into iam.acls (id, organization_id, canonical_hash, canonical_json, policy_version, created_by)
                values (?, ?, sha256('succession source acl'), '{}', 1, ?)
                """, sourceAcl, org, account);
        jdbc.update("""
                insert into iam.aces (acl_id, principal_id, action, effect, valid_from, created_by)
                values (?, ?, 'READ', 'ALLOW', now() - interval '1 second', ?)
                """, sourceAcl, sourcePrincipal, account);
        jdbc.update("insert into iam.secured_resources (id, organization_id, resource_type, owner_id) values (?, ?, 'FOLDER', ?)",
                handedFolder, org, account);
        jdbc.update("insert into intake.document_folders (id, organization_id, owner_department_id, name, created_by) values (?, ?, ?, 'Team folder', ?)",
                handedFolder, org, source, account);
        jdbc.update("""
                insert into iam.resource_policies (resource_id, organization_id, owner_department_id, acl_id,
                    classification_level, sharing_scope, department_scope_mode, customer_scope_mode, project_scope_mode,
                    effective_policy_hash)
                values (?, ?, ?, ?, 1, 'DEPARTMENT', 'NOT_APPLICABLE', 'NOT_APPLICABLE', 'NOT_APPLICABLE', sha256('handed'))
                """, handedFolder, org, source, sourceAcl);
        var created = keyedRequest(client, "/api/v1/org-change-events", """
                {"from_department_id":"%s","to_department_id":"%s","effective_at":"2026-01-01T00:00:00Z"}
                """.formatted(source, successor), cookie, token, "succession-test");
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        var id = JSON.readTree(created.body()).get("event_id").asString();
        var path = "/api/v1/org-change-events/" + id;
        var preview = authRequest(client, "POST", path + "/preview", "{\"expected_version\":0}", cookie, token);
        assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
        assertThat(JSON.readTree(preview.body()).get("resources").asInt()).isEqualTo(3);
        var sourceApproval = "{\"approval_kind\":\"SOURCE_OWNER\",\"expected_version\":1,\"comment\":\"Validated inventory\"}";
        assertThat(authRequest(client, "POST", path + "/approvals", sourceApproval, cookie, token).statusCode())
                .isEqualTo(403);
        var owner = signInTestUser(client, "00092", "synthetic-former-owner");
        var ownerToken = csrf(client, owner);
        var accepted = authRequest(client, "POST", path + "/approvals", sourceApproval, owner, ownerToken);
        assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(201);
        var policyApproval = sourceApproval.replace("SOURCE_OWNER", "POLICY").replace("version\":1", "version\":2");
        assertThat(authRequest(client, "POST", path + "/approvals", policyApproval, owner, ownerToken).statusCode())
                .isEqualTo(409);
        var independent = signInTestUser(client, "00081", "synthetic-reviewer-password");
        var both = authRequest(client, "POST", path + "/approvals", policyApproval, independent, csrf(client, independent));
        assertThat(both.statusCode()).as(both.body()).isEqualTo(201);
        assertThat(JSON.readTree(both.body()).get("state").asString()).isEqualTo("APPROVED");
        var applied = authRequest(client, "POST", path + "/apply", "{\"expected_version\":3}", cookie, token);
        assertThat(applied.statusCode()).as(applied.body()).isEqualTo(200);
        assertThat(JSON.readTree(applied.body()).get("state").asString()).isEqualTo("APPLIED");
        assertThat(jdbc.queryForObject("select owner_department_id from intake.document_folders where id = ?", UUID.class, folder))
                .isEqualTo(successor);
        assertThat(jdbc.queryForObject("select acl_id from iam.resource_policies where resource_id = ?", UUID.class, folder))
                .isEqualTo(loginFixtureId(53));
        assertThat(jdbc.queryForList("""
                select a.principal_id from iam.resource_policies p join iam.aces a on a.acl_id = p.acl_id
                 where p.resource_id = ? and a.action = 'READ'
                """, UUID.class, handedFolder)).containsExactly(loginFixtureId(52));
        var items = authRequest(client, "GET", path + "/manual-items", null, cookie, null);
        assertThat(items.statusCode()).as(items.body()).isEqualTo(200);
        assertThat(items.body()).contains(folder.toString(), voice.toString(), "PENDING_REVIEW", "RESOLVED")
                .doesNotContain("Unshared folder");
    }

    /** Repeated failures lock sign-in for the employee number, existing or not, without revealing which. */
    private void exerciseLoginThrottle(HttpClient client, UUID organization) throws Exception {
        for (var employee : List.of("00043", "99999")) {
            var pre = csrf(client, null);
            var body = """
                    {"organization_id":"%s","employee_number":"%s","password":"wrong-credential-canary"}
                    """.formatted(organization, employee);
            for (int attempt = 0; attempt < 5; attempt++) {
                assertThat(authRequest(client, "POST", "/api/v1/sessions", body, pre.cookie(), pre).statusCode())
                        .isEqualTo(401);
            }
            var locked = authRequest(client, "POST", "/api/v1/sessions", body.replace("wrong-credential-canary",
                    "test-only-credential-canary"), pre.cookie(), pre);
            assertThat(locked.statusCode()).as(locked.body()).isEqualTo(429);
            assertThat(locked.body()).contains("LOGIN_LOCKED");
        }
        jdbc.update("delete from iam.login_attempts where organization_id = ?", organization);
    }

    private String signInTestUser(HttpClient client, String employee, String password) throws Exception {
        var preLogin = csrf(client, null);
        var login = authRequest(client, "POST", "/api/v1/sessions", """
                {"organization_id":"%s","employee_number":"%s","password":"%s"}
                """.formatted(loginFixtureId(1), employee, password), preLogin.cookie(), preLogin);
        assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
        return cookie(login);
    }

    private void exerciseVoiceAndCase(HttpClient client, String cookie, Csrf token, UUID document,
                                     UUID publishedVersion) throws Exception {
        var department = loginFixtureId(2);
        var actor = loginFixtureId(21);
        var intake = keyedRequest(client, "/api/v1/issues/intake", """
                {"title":"Manual VOC sample@example.org","body":"VOC body canary 010-9876-5432","product_code":"TEST",
                 "received_at":"2026-01-01T00:00:00Z"}
                """, cookie, token, "voice-1");
        assertThat(intake.statusCode()).as(intake.body()).isEqualTo(202);
        var voice = UUID.fromString(JSON.readTree(intake.body()).get("issue_id").asString());
        var triage = "/api/v1/issues/" + voice + "/triage";
        var triageBody = """
                {"type_final":"INQUIRY","urgency_final":"NORMAL","primary_department_id":"%s","handler_id":"%s",
                 "expected_version":0}
                """.formatted(department, actor);
        jdbc.update("update iam.employments set clearance_level = 3 where id = ?", loginFixtureId(31));
        var voicePath = "/api/v1/issues/" + voice;
        var raw = authRequest(client, "GET", voicePath + "/raw", null, cookie, null);
        assertThat(raw.statusCode()).as(raw.body()).isEqualTo(200);
        assertThat(raw.headers().firstValue("Cache-Control")).hasValue("no-store");
        assertThat(raw.body()).contains("sample@example.org", "010-9876-5432");
        assertThat(jdbc.queryForObject("""
                select count(*) from audit.audit_events
                 where target_resource_id = ? and action = 'READ_RAW' and decision = 'ALLOW'
                """, Integer.class, voice)).isOne();
        var unclean = authRequest(client, "GET", voicePath, null, cookie, null);
        assertThat(unclean.statusCode()).as(unclean.body()).isEqualTo(200);
        assertThat(JSON.readTree(unclean.body()).get("cleanText").isNull()).isTrue();
        assertThat(unclean.body()).doesNotContain("VOC body canary", "sample@example.org");
        assertThat(authRequest(client, "GET", "/api/v1/issues", null, cookie, null).body())
                .contains(voice.toString()).doesNotContain("VOC body canary");
        assertThat(keyedRequest(client, triage, triageBody, cookie, token, "triage-1").statusCode()).isEqualTo(409);
        assertThat(voiceJobs.processNext()).isTrue();
        var cleaned = authRequest(client, "GET", voicePath, null, cookie, null);
        assertThat(cleaned.statusCode()).as(cleaned.body()).isEqualTo(200);
        assertThat(cleaned.body()).contains("VOC body canary", "[전화번호]", "[이메일]", "DUMMY")
                .doesNotContain("sample@example.org", "010-9876-5432");
        assertThat(JSON.readTree(cleaned.body()).get("canTriage").asBoolean()).isTrue();
        var similar = authRequest(client, "GET", voicePath + "/similar", null, cookie, null);
        assertThat(similar.statusCode()).as(similar.body()).isEqualTo(200);
        assertThat(JSON.readTree(similar.body()).isArray()).isTrue();
        assertThat(similar.body()).doesNotContain("\"id\":\"" + voice + "\"");
        assertThat(authRequest(client, "GET", "/api/v1/issues/" + UUID.randomUUID() + "/similar", null, cookie, null)
                .statusCode()).isEqualTo(404);
        var classification = authRequest(client, "POST", "/api/v1/feedback", """
                {"target":"CLASSIFICATION","issue_id":"%s","rating":"NOT_HELPFUL","reason_code":"WRONG_URGENCY"}
                """.formatted(voice), cookie, token);
        assertThat(classification.statusCode()).as(classification.body()).isEqualTo(201);
        var currentTriage = triageBody.replace("\"expected_version\":0", "\"expected_version\":1");
        assertThat(keyedRequest(client, triage, currentTriage.replace("INQUIRY", "COMPLAINT"), cookie, token,
                "triage-override").statusCode()).isEqualTo(422);
        var triaged = keyedRequest(client, triage, currentTriage, cookie, token, "triage-1");
        assertThat(triaged.statusCode()).as(triaged.body()).isEqualTo(200);
        var caseId = UUID.fromString(JSON.readTree(triaged.body()).get("issue_id").asString());
        assertThat(caseId).as("triage keeps the issue id (ADR18)").isEqualTo(voice);
        assertThat(JSON.readTree(triaged.body()).get("row_version").asLong()).isEqualTo(2L);
        assertThat(jdbc.queryForObject("select state from casework.issues where id = ?", String.class, caseId))
                .isEqualTo("OPEN");
        var openedCase = authRequest(client, "GET", "/api/v1/issues/" + caseId, null, cookie, null);
        assertThat(openedCase.statusCode()).as(openedCase.body()).isEqualTo(200);
        assertThat(JSON.readTree(openedCase.body()).get("canDecide").asBoolean()).isTrue();
        assertThat(authRequest(client, "GET", "/api/v1/issues", null, cookie, null).body()).contains(caseId.toString());
        exerciseCaseAssignmentAndLink(client, cookie, token, caseId, department, actor);
        exerciseCollaboration(client, cookie, token, caseId, voicePath, document, publishedVersion);
        exerciseCrossDepartmentTriage(client, cookie, token);
        var close = "/api/v1/issues/" + caseId + "/close";
        var closed = keyedRequest(client, close, """
                {"close_type":"NO_REPLY_NEEDED","close_note":"No reply required","expected_version":4}
                """, cookie, token, "close-1");
        assertThat(closed.statusCode()).as(closed.body()).isEqualTo(200);
        var closedCase = authRequest(client, "GET", "/api/v1/issues/" + caseId, null, cookie, null);
        assertThat(closedCase.statusCode()).as(closedCase.body()).isEqualTo(200);
        assertThat(closedCase.body()).contains("NO_REPLY_NEEDED", "No reply required");
        assertThat(JSON.readTree(closedCase.body()).get("canDecide").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("select close_type from casework.issues where id = ?", String.class, caseId))
                .isEqualTo("NO_REPLY_NEEDED");
        assertThat(jdbc.queryForObject("select count(*) from casework.outcomes where issue_id = ?", Integer.class,
                caseId)).isZero();
        exerciseKnowledgeCandidate(client, cookie, token, caseId);

        var draftPath = "/api/v1/issues/" + caseId + "/knowledge-drafts";
        var draftInput = "{\"title\":\"Case knowledge\",\"applicability\":\"Duplicate issues\",\"expected_version\":5}";
        assertThat(keyedRequest(client, draftPath, draftInput, cookie, token, "case-draft").statusCode()).isEqualTo(403);
        jdbc.update("update iam.employments set clearance_level = 3 where id = ?", loginFixtureId(83));
        var drafter = signInTestUser(client, "00081", "synthetic-reviewer-password");
        var draftToken = csrf(client, drafter);
        var created = keyedRequest(client, draftPath, draftInput, drafter, draftToken, "case-draft");
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        assertThat(keyedRequest(client, draftPath, draftInput, drafter, draftToken, "case-draft").body()).isEqualTo(created.body());
        var draft = JSON.readTree(created.body());
        var version = UUID.fromString(draft.get("versionId").asString());
        var detail = authRequest(client, "GET", "/api/v1/knowledge/versions/" + version, null, drafter, null);
        assertThat(detail.statusCode()).as(detail.body()).isEqualTo(200);
        assertThat(JSON.readTree(detail.body()).get("canSubmit").asBoolean()).isTrue();
        var submitPath = "/api/v1/knowledge/" + draft.get("knowledgeId").asString() + "/versions/" + version + "/submit";
        var submitBody = "{\"reason\":\"Review the Case outcome\",\"expected_version\":0}";
        var unreadable = authRequest(client, "POST", submitPath, submitBody, drafter, draftToken);
        assertThat(unreadable.statusCode()).as(unreadable.body()).isEqualTo(409);
        assertThat(unreadable.body()).contains("AGREEMENT_READER_REQUIRED");
        assertThat(jdbc.queryForObject("select state from knowledge.knowledge_versions where id = ?", String.class, version))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select count(*) from knowledge.approval_lines where version_id = ?",
                Integer.class, version)).isZero();
        jdbc.update("""
                insert into iam.aces (acl_id, principal_id, action, effect, valid_from, created_by)
                select distinct p.acl_id, a.id, 'READ', 'ALLOW', now() - interval '1 second', ?
                  from iam.resource_policies p join iam.principals a on a.department_id = ?
                 where p.resource_id = ? or p.resource_id = ?
                """, actor, loginFixtureId(3), caseId, version);
        var withdrawn = authRequest(client, "POST", submitPath, submitBody, drafter, draftToken);
        assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);
        var withdrawPath = submitPath.replace("/submit", "/withdraw");
        assertThat(authRequest(client, "POST", withdrawPath, "{\"reason\":\"Recall\",\"expected_version\":1}",
                cookie, token).statusCode()).as("only the drafter withdraws").isIn(403, 404);
        var recalled = authRequest(client, "POST", withdrawPath, "{\"reason\":\"Recall\",\"expected_version\":1}",
                drafter, draftToken);
        assertThat(recalled.statusCode()).as(recalled.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select state from knowledge.knowledge_versions where id = ?", String.class, version))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("""
                select count(*) from knowledge.approval_lines where version_id = ? and state = 'WITHDRAWN'
                """, Integer.class, version)).isOne();
        assertThat(jdbc.queryForObject("""
                select count(*) from distribution.distributions where version_id = ? and state = 'PLANNED'
                """, Integer.class, version)).isZero();
        // After a rejection the issue's knowledge setting is off: the draft cannot be submitted until it is asked again.
        jdbc.update("""
                update casework.issues set knowledge_requested = false, knowledge_requested_by = null,
                    knowledge_requested_at = null where id = ?
                """, caseId);
        var rejected = authRequest(client, "POST", submitPath, submitBody.replace(":0", ":2"), drafter, draftToken);
        assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(409);
        assertThat(rejected.body()).contains("KNOWLEDGE_REJECTED");
        var askedAgain = keyedRequest(client, draftPath, draftInput, drafter, draftToken, "case-draft-again");
        assertThat(askedAgain.statusCode()).as(askedAgain.body()).isEqualTo(201);
        assertThat(JSON.readTree(askedAgain.body()).get("versionId").asString()).isEqualTo(version.toString());
        assertThat(jdbc.queryForObject("select knowledge_requested from casework.issues where id = ?", Boolean.class,
                caseId)).isTrue();
        var submit = authRequest(client, "POST", submitPath, submitBody.replace(":0", ":2"), drafter, draftToken);
        assertThat(submit.statusCode()).as(submit.body()).isEqualTo(200);
        var finalStep = "/api/v1/approval-steps/" + JSON.readTree(submit.body()).get("step_id").asString() + "/decision";
        var approve = "{\"decision\":\"APPROVE\",\"expected_version\":0}";
        assertThat(keyedRequest(client, finalStep, approve, cookie, token, "case-final").statusCode()).isEqualTo(409);
        var agreement = jdbc.queryForObject("""
                select s.id from knowledge.approval_line_steps s join knowledge.approval_lines l on l.id = s.line_id
                 where l.version_id = ? and s.step_kind = 'AGREE' and s.state = 'OPEN'
                """, UUID.class, version);
        var agreementPath = "/api/v1/approval-steps/" + agreement + "/decision";
        var related = signInTestUser(client, "00043", "test-only-credential-canary");
        var relatedToken = csrf(client, related);
        var agreed = keyedRequest(client, agreementPath, approve, related, relatedToken, "case-agree");
        assertThat(agreed.statusCode()).as(agreed.body()).isEqualTo(200);
        var finalApproval = keyedRequest(client, finalStep, approve.replace("0", "1"), cookie, token, "case-final");
        assertThat(finalApproval.statusCode()).as(finalApproval.body()).isEqualTo(202);
        assertThat(jdbc.queryForObject("select state from casework.outcomes where issue_id = ?", String.class, caseId))
                .isEqualTo("VERIFIED");
        assertThat(jdbc.queryForObject("select state from knowledge.knowledge_versions where id = ?", String.class, version))
                .isEqualTo("PUBLISHED");
        assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, related, relatedToken).statusCode()).isEqualTo(204);
        assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, drafter, draftToken).statusCode()).isEqualTo(204);

        exerciseVoiceImport(client, cookie, token);
    }

    private void exerciseCrossDepartmentTriage(HttpClient client, String cookie, Csrf token) throws Exception {
        var support = loginFixtureId(3);
        var handler = loginFixtureId(22);
        jdbc.update("""
                insert into iam.policy_template_entries (template_id, subject_kind, action, effect)
                values (?, 'PRIMARY_DEPARTMENT', 'READ', 'ALLOW')
                """, loginFixtureId(62));
        var supportCase = UUID.randomUUID();
        jdbc.update("""
                insert into iam.policy_templates (id, organization_id, department_id, resource_type, classification_level,
                    sharing_scope, department_scope_mode, customer_scope_mode, project_scope_mode, inherit_acl, status,
                    policy_change_id, created_by, activated_at)
                values (?, ?, ?, 'ISSUE', 3, 'DEPARTMENT', 'NOT_APPLICABLE', 'NOT_APPLICABLE', 'NOT_APPLICABLE', true,
                    'ACTIVE', ?, ?, now())
                """, supportCase, loginFixtureId(1), support, loginFixtureId(59), loginFixtureId(21));
        jdbc.update("""
                insert into iam.policy_template_entries (template_id, subject_kind, action, effect)
                select ?, 'PRIMARY_DEPARTMENT', a.action, 'ALLOW' from (values ('READ'), ('DECIDE')) a(action)
                """, supportCase);
        var triage = """
                {"type_final":"INQUIRY","urgency_final":"NORMAL","primary_department_id":"%s","handler_id":"%s",
                 "override_reason":"Handled by the support team","expected_version":1}
                """.formatted(support, handler);

        var voice = crossDepartmentVoice(client, cookie, token, "cross-1", "Support should handle this");
        var triaged = keyedRequest(client, "/api/v1/issues/" + voice + "/triage", triage, cookie, token, "cross-triage-1");
        assertThat(triaged.statusCode()).as(triaged.body()).isEqualTo(200);
        var caseId = UUID.fromString(JSON.readTree(triaged.body()).get("issue_id").asString());
        assertThat(jdbc.queryForObject("""
                select count(*) from audit.audit_events where target_resource_id = ? and action = 'POLICY_REHOMED'
                """, Integer.class, voice)).isOne();
        assertThat(jdbc.queryForObject("select owner_department_id from iam.resource_policies where resource_id = ?",
                UUID.class, caseId)).isEqualTo(support);
        var supportCookie = signInTestUser(client, "00043", "test-only-credential-canary");
        var supportToken = csrf(client, supportCookie);
        var opened = authRequest(client, "GET", "/api/v1/issues/" + caseId, null, supportCookie, null);
        assertThat(opened.statusCode()).as(opened.body()).isEqualTo(200);
        assertThat(JSON.readTree(opened.body()).get("canDecide").asBoolean()).isTrue();
        assertThat(authRequest(client, "GET", "/api/v1/issues/" + voice, null, supportCookie, null).statusCode())
                .isEqualTo(200);
        exerciseKnowledgeSetting(client, supportCookie, supportToken, caseId);

        jdbc.update("""
                delete from iam.policy_template_entries
                 where template_id = ? and subject_kind = 'PRIMARY_DEPARTMENT' and action = 'READ'
                """, supportCase);
        var blocked = crossDepartmentVoice(client, cookie, token, "cross-2", "Support cannot read this issue");
        var rejected = keyedRequest(client, "/api/v1/issues/" + blocked + "/triage", triage, cookie, token, "cross-triage-2");
        assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(409);
        assertThat(rejected.body()).contains("PRIMARY_DEPARTMENT_CANNOT_READ");
        assertThat(jdbc.queryForObject("select state from casework.issues where id = ?", String.class, blocked))
                .isEqualTo("ANALYZED");
        assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, supportCookie, supportToken)
                .statusCode()).isEqualTo(204);
    }

    /** The AI knowledge setting chosen before closing creates the draft after close (design 3.3.5). */
    private void exerciseKnowledgeSetting(HttpClient client, String cookie, Csrf token, UUID caseId) throws Exception {
        var casePath = "/api/v1/issues/" + caseId;
        var version = JSON.readTree(authRequest(client, "GET", casePath, null, cookie, null).body()).get("rowVersion").asLong();
        var enabled = authRequest(client, "PUT", casePath + "/knowledge-setting",
                "{\"enabled\":true,\"expected_version\":%d}".formatted(version), cookie, token);
        assertThat(enabled.statusCode()).as(enabled.body()).isEqualTo(200);
        var detail = JSON.readTree(authRequest(client, "GET", casePath, null, cookie, null).body());
        assertThat(detail.get("knowledgeRequested").asBoolean()).isTrue();
        assertThat(authRequest(client, "PUT", casePath + "/knowledge-setting",
                "{\"enabled\":false,\"expected_version\":%d}".formatted(version + 1), cookie, token).statusCode())
                .isEqualTo(200);
        // ADR18: "지식으로 남기기" is chosen on the close itself.
        var closed = keyedRequest(client, casePath + "/close", """
                {"close_type":"NO_REPLY_NEEDED","close_note":"Handled as a known issue","keep_as_knowledge":true,
                 "expected_version":%d}
                """.formatted(version + 2), cookie, token, "setting-close");
        assertThat(closed.statusCode()).as(closed.body()).isEqualTo(200);
        assertThat(JSON.readTree(closed.body()).has("job_id")).isTrue();
        assertThat(authRequest(client, "PUT", casePath + "/knowledge-setting",
                "{\"enabled\":false,\"expected_version\":%d}".formatted(version + 3), cookie, token).statusCode())
                .isEqualTo(409);

        assertThat(IssueKnowledgeDraftScheduler.draftNext(caseDrafts)).isTrue();
        assertThat(jdbc.queryForObject("""
                select state || ':' || last_error_code from ops.outbox
                 where aggregate_id = ? and event_type = 'KnowledgeDraftRequested'
                """, String.class, caseId)).isEqualTo("RETRY_WAIT:HTTP_409");
        var template = UUID.randomUUID();
        jdbc.update("""
                insert into iam.policy_templates (id, organization_id, department_id, resource_type, classification_level,
                    sharing_scope, department_scope_mode, customer_scope_mode, project_scope_mode, inherit_acl, status,
                    policy_change_id, created_by, activated_at)
                values (?, ?, ?, 'KNOWLEDGE_VERSION', 3, 'DEPARTMENT', 'NOT_APPLICABLE', 'NOT_APPLICABLE',
                    'NOT_APPLICABLE', true, 'ACTIVE', ?, ?, now())
                """, template, loginFixtureId(1), loginFixtureId(3), loginFixtureId(59), loginFixtureId(21));
        jdbc.update("""
                insert into iam.policy_template_entries (template_id, subject_kind, action, effect)
                select ?, 'OWNER_DEPARTMENT', a.action, 'ALLOW' from (values ('READ'), ('WRITE'), ('SUBMIT')) a(action)
                """, template);
        jdbc.update("""
                update ops.outbox set available_at = now() where aggregate_id = ? and event_type = 'KnowledgeDraftRequested'
                """, caseId);
        assertThat(IssueKnowledgeDraftScheduler.draftNext(caseDrafts)).isTrue();
        assertThat(jdbc.queryForObject("""
                select state from ops.outbox where aggregate_id = ? and event_type = 'KnowledgeDraftRequested'
                """, String.class, caseId)).isEqualTo("SUCCEEDED");
        var draft = jdbc.queryForMap("""
                select v.id, v.knowledge_id, v.created_by, v.body from knowledge.issue_draft_origins o
                  join knowledge.knowledge_versions v on v.id = o.version_id where o.issue_id = ?
                """, caseId);
        assertThat(draft.get("created_by")).isEqualTo(loginFixtureId(22));
        assertThat((String) draft.get("body")).contains("Handled as a known issue", IssueKnowledge.PLACEHOLDER);
        var submit = authRequest(client, "POST",
                "/api/v1/knowledge/" + draft.get("knowledge_id") + "/versions/" + draft.get("id") + "/submit",
                "{\"reason\":\"Review the FAQ\",\"expected_version\":0}", cookie, token);
        assertThat(submit.statusCode()).as(submit.body()).isEqualTo(422);
        assertThat(submit.body()).contains("DRAFT_PLACEHOLDER");
    }

    /** A collaborative Case closed without the AI knowledge setting becomes a candidate (design 3.6). */
    private void exerciseKnowledgeCandidate(HttpClient client, String cookie, Csrf token, UUID caseId) throws Exception {
        assertThat(followUps.detect()).isPositive();
        var listed = authRequest(client, "GET", "/api/v1/knowledge-candidates", null, cookie, null);
        assertThat(listed.statusCode()).as(listed.body()).isEqualTo(200);
        var candidate = java.util.stream.StreamSupport.stream(JSON.readTree(listed.body()).spliterator(), false)
                .filter(item -> item.get("issues").toString().contains(caseId.toString())).findFirst().orElseThrow();
        assertThat(candidate.get("signal").asString()).isEqualTo("MULTI_DEPT");
        assertThat(followUps.detect()).isZero();
        var promoted = authRequest(client, "POST", "/api/v1/knowledge-candidates/" + candidate.get("id").asString()
                + "/promote", "{\"issue_id\":\"%s\",\"expected_version\":0}".formatted(caseId), cookie, token);
        assertThat(promoted.statusCode()).as(promoted.body()).isEqualTo(200);
        assertThat(authRequest(client, "GET", "/api/v1/knowledge-candidates", null, cookie, null).body())
                .doesNotContain(candidate.get("id").asString());
    }

    private UUID crossDepartmentVoice(HttpClient client, String cookie, Csrf token, String key, String body) throws Exception {
        var intake = keyedRequest(client, "/api/v1/issues/intake", """
                {"title":"Cross-department VOC","body":"%s","product_code":"TEST","received_at":"2026-01-02T00:00:00Z"}
                """.formatted(body), cookie, token, key);
        assertThat(intake.statusCode()).as(intake.body()).isEqualTo(202);
        assertThat(voiceJobs.processNext()).isTrue();
        return UUID.fromString(JSON.readTree(intake.body()).get("issue_id").asString());
    }

    private void exerciseCaseAssignmentAndLink(HttpClient client, String cookie, Csrf token, UUID caseId,
                                               UUID department, UUID actor) throws Exception {
        var intake = keyedRequest(client, "/api/v1/issues/intake", """
                {"title":"Second VOC","body":"Additional input","product_code":"TEST",
                 "received_at":"2026-01-01T01:00:00Z"}
                """, cookie, token, "voice-2");
        assertThat(intake.statusCode()).as(intake.body()).isEqualTo(202);
        var voice = UUID.fromString(JSON.readTree(intake.body()).get("issue_id").asString());
        assertThat(voiceJobs.processNext()).isTrue();
        var duplicatePath = "/api/v1/issues/" + voice + "/duplicate";
        var duplicateBody = "{\"target_issue_id\":\"%s\",\"note\":\"Same symptom\",\"expected_version\":1}";
        assertThat(keyedRequest(client, duplicatePath, duplicateBody.formatted(UUID.randomUUID()), cookie, token,
                "voice-duplicate-missing").statusCode()).isEqualTo(404);
        var duplicated = keyedRequest(client, duplicatePath, duplicateBody.formatted(caseId), cookie, token, "voice-duplicate");
        assertThat(duplicated.statusCode()).as(duplicated.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select state || ':' || closed_reason from casework.issues where id = ?",
                String.class, voice)).isEqualTo("CLOSED:DUPLICATE");
        assertThat(jdbc.queryForObject("""
                select count(*) from casework.issue_links where from_issue_id = ? and to_issue_id = ?
                   and link_type = 'DUPLICATE_OF' and removed_at is null
                """, Integer.class, voice, caseId)).isOne();
        var withLink = JSON.readTree(authRequest(client, "GET", "/api/v1/issues/" + caseId, null, cookie, null).body());
        assertThat(withLink.get("links").get(0).get("direction").asString()).isEqualTo("IN");
        assertThat(withLink.get("links").get(0).get("issueId").asString()).isEqualTo(voice.toString());
        var related = "/api/v1/issues/" + caseId + "/links";
        var linkBody = "{\"target_issue_id\":\"%s\",\"link_type\":\"RELATES_TO\"}".formatted(voice);
        var link = authRequest(client, "POST", related, linkBody, cookie, token);
        assertThat(link.statusCode()).as(link.body()).isEqualTo(201);
        assertThat(authRequest(client, "POST", related, linkBody, cookie, token).statusCode()).isEqualTo(409);
        assertThat(authRequest(client, "POST", related, linkBody.replace("RELATES_TO", "DUPLICATE_OF"), cookie, token)
                .statusCode()).isEqualTo(422);
        var linkId = JSON.readTree(link.body()).get("link_id").asString();
        assertThat(authRequest(client, "POST", related + "/" + linkId + "/remove", "{\"reason\":\"Not related\"}",
                cookie, token).statusCode()).isEqualTo(200);
        var casePath = "/api/v1/issues/" + caseId;
        var options = authRequest(client, "GET", casePath + "/handler", null, cookie, null);
        assertThat(options.statusCode()).as(options.body()).isEqualTo(200);
        assertThat(options.body()).contains(actor.toString(), loginFixtureId(81).toString())
                .doesNotContain(loginFixtureId(22).toString());
        var assigned = authRequest(client, "POST", casePath + "/handler", """
                {"handler_id":"%s","reason":"Transfer to another officer","expected_version":2}
                """.formatted(loginFixtureId(81)), cookie, token);
        assertThat(assigned.statusCode()).as(assigned.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from casework.issue_assignments where issue_id = ?",
                Integer.class, caseId)).isEqualTo(2);
        var decision = authRequest(client, "POST", casePath + "/decisions", """
                {"decision":"Review the work","reason":"Record an action plan","expected_version":3}
                """, cookie, token);
        assertThat(decision.statusCode()).as(decision.body()).isEqualTo(201);
    }

    private void exerciseCollaboration(HttpClient client, String primaryCookie, Csrf primaryCsrf, UUID caseId,
                                       String voicePath, UUID document, UUID publishedVersion) throws Exception {
        var primaryTasks = "/api/v1/issues/" + caseId + "/department-tasks";
        var body = """
                {"department_id":"%s","task_type":"REVIEW","required":true,"request_note":"Please review resolution"}
                """.formatted(loginFixtureId(3));
        var possible = authRequest(client, "GET", primaryTasks, null, primaryCookie, null);
        assertThat(possible.statusCode()).as(possible.body()).isEqualTo(200);
        assertThat(JSON.readTree(possible.body()).get("canRequest").asBoolean()).isTrue();
        var created = keyedRequest(client, primaryTasks, body, primaryCookie, primaryCsrf, "task-1");
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        assertThat(keyedRequest(client, primaryTasks, body, primaryCookie, primaryCsrf, "task-1").body())
                .isEqualTo(created.body());
        var taskId = JSON.readTree(created.body()).get("task_id").asString();
        var taskPath = "/api/v1/department-tasks/" + taskId;
        assertThat(keyedRequest(client, "/api/v1/issues/" + caseId + "/close",
                "{\"close_type\":\"NO_REPLY_NEEDED\",\"close_note\":\"Test\",\"expected_version\":4}",
                primaryCookie, primaryCsrf, "blocked-close").statusCode()).isEqualTo(409);
        assertThat(authRequest(client, "POST", taskPath + "/accept", "{\"expected_version\":0}",
                primaryCookie, primaryCsrf).statusCode()).isEqualTo(404);

        jdbc.update("update iam.employments set clearance_level = 3 where id = ?", loginFixtureId(32));
        jdbc.update("insert into iam.role_bindings (assignment_id, role_id) values (?, ?) on conflict do nothing",
                loginFixtureId(43), loginFixtureId(51));
        var loginCsrf = csrf(client, null);
        var login = authRequest(client, "POST", "/api/v1/sessions", """
                {"organization_id":"%s","employee_number":"00043","password":"test-only-credential-canary"}
                """.formatted(loginFixtureId(1)), loginCsrf.cookie(), loginCsrf);
        assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
        var collaboratorCookie = cookie(login);
        var collaboratorCsrf = csrf(client, collaboratorCookie);
        assertThat(authRequest(client, "GET", "/api/v1/department-tasks", null, collaboratorCookie, null).body())
                .contains(taskId, "Please review resolution");
        assertThat(authRequest(client, "GET", voicePath, null, collaboratorCookie, null).statusCode()).isEqualTo(404);
        assertThat(authRequest(client, "GET", voicePath + "/raw", null, collaboratorCookie, null).statusCode()).isEqualTo(404);
        assertThat(authRequest(client, "GET", "/api/v1/issues/" + caseId, null, collaboratorCookie, null).statusCode())
                .isEqualTo(404);
        assertThat(authRequest(client, "POST", taskPath + "/return",
                "{\"expected_version\":0,\"reason\":\"Need more context\"}", collaboratorCookie, collaboratorCsrf)
                .statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "POST", taskPath + "/request", "{\"expected_version\":1}",
                primaryCookie, primaryCsrf).statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "POST", taskPath + "/accept", "{\"expected_version\":0}",
                collaboratorCookie, collaboratorCsrf).statusCode()).isEqualTo(409);
        assertThat(authRequest(client, "POST", taskPath + "/accept", "{\"expected_version\":2}",
                collaboratorCookie, collaboratorCsrf).statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "POST", taskPath + "/start", "{\"expected_version\":3}",
                collaboratorCookie, collaboratorCsrf).statusCode()).isEqualTo(200);
        var opinion = authRequest(client, "POST", taskPath + "/opinions",
                "{\"stance\":\"SUPPORT\",\"body\":\"Review canary opinion\"}", collaboratorCookie, collaboratorCsrf);
        assertThat(opinion.statusCode()).as(opinion.body()).isEqualTo(201);
        var action = authRequest(client, "POST", taskPath + "/actions",
                "{\"description\":\"Review canary action\"}", collaboratorCookie, collaboratorCsrf);
        assertThat(action.statusCode()).as(action.body()).isEqualTo(201);
        var reference = "{\"document_version_id\":\"%s\",\"usage_type\":\"REFERENCED\"}".formatted(publishedVersion);
        var unreadable = authRequest(client, "POST", taskPath + "/references",
                reference, collaboratorCookie, collaboratorCsrf);
        assertThat(unreadable.statusCode()).isEqualTo(404);

        jdbc.update("""
                insert into iam.principals (organization_id, kind, department_id) values (?, 'DEPARTMENT', ?)
                on conflict do nothing
                """, loginFixtureId(1), loginFixtureId(3));
        jdbc.update("""
                insert into iam.aces(acl_id, principal_id, action, effect, valid_from, created_by)
                select policy.acl_id, principal.id, 'READ', 'ALLOW', now(), ?
                  from iam.resource_policies policy join iam.principals principal
                    on principal.organization_id = policy.organization_id and principal.department_id = ?
                 where policy.resource_id = ?
                """, loginFixtureId(21), loginFixtureId(3), document);
        var savedReference = authRequest(client, "POST", taskPath + "/references",
                reference, collaboratorCookie, collaboratorCsrf);
        assertThat(savedReference.statusCode()).as(savedReference.body()).isEqualTo(201);
        var records = authRequest(client, "GET", taskPath + "/records", null, collaboratorCookie, null);
        assertThat(records.statusCode()).as(records.body()).isEqualTo(200);
        assertThat(records.body()).contains(publishedVersion.toString());
        jdbc.update("update iam.resource_policies set blocked = true, blocked_reason = 'Test source revocation' where resource_id = ?",
                document);
        try {
            var hidden = authRequest(client, "GET", taskPath + "/records", null, collaboratorCookie, null);
            assertThat(hidden.statusCode()).as(hidden.body()).isEqualTo(200);
            assertThat(hidden.body()).doesNotContain(publishedVersion.toString());
        } finally {
            jdbc.update("update iam.resource_policies set blocked = false, blocked_reason = null where resource_id = ?", document);
        }
        assertThat(authRequest(client, "GET", taskPath + "/records", null, primaryCookie, null).body())
                .contains("Review canary opinion", "Review canary action");
        assertThat(authRequest(client, "POST", taskPath + "/complete", "{\"expected_version\":4,\"completion_note\":\"Reviewed\"}",
                collaboratorCookie, collaboratorCsrf).statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "POST", taskPath + "/opinions",
                "{\"stance\":\"HOLD\",\"body\":\"Too late\"}", collaboratorCookie, collaboratorCsrf)
                .statusCode()).isEqualTo(409);

        var optional = keyedRequest(client, primaryTasks, body.replace("REVIEW", "WORK").replace("true", "false"),
                primaryCookie, primaryCsrf, "task-2");
        assertThat(optional.statusCode()).as(optional.body()).isEqualTo(201);
        var optionalId = JSON.readTree(optional.body()).get("task_id").asString();
        assertThat(authRequest(client, "POST", "/api/v1/department-tasks/" + optionalId + "/cancel",
                "{\"expected_version\":0,\"reason\":\"No longer needed\"}", primaryCookie, primaryCsrf)
                .statusCode()).isEqualTo(200);
        assertThat(authRequest(client, "GET", "/api/v1/department-tasks", null, collaboratorCookie, null).body())
                .doesNotContain(optionalId);
        assertThat(authRequest(client, "GET", "/api/v1/department-tasks/" + optionalId + "/records", null, collaboratorCookie, null)
                .statusCode()).isEqualTo(404);
        assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, collaboratorCookie, collaboratorCsrf)
                .statusCode()).isEqualTo(204);
    }

    private void exerciseVoiceImport(HttpClient client, String cookie, Csrf token) throws Exception {
        var csv = """
                title,body,product_code,received_at,external_id
                First,"요청, 첫 줄
                ""인용문""\",TEST,2026-01-02T10:00:00+09:00,ext-1
                Pending,"주소: 비공개 데이터",TEST,2026-01-02T11:00:00+09:00,ext-2
                """;
        var boundary = "ekl-csv-test";
        var file = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voc.csv\""
                + "\r\nContent-Type: text/csv\r\n\r\n" + csv + "\r\n--" + boundary + "--\r\n";
        var path = "/api/v1/issues/import";
        var accepted = uploadMultipart(client, cookie, token, path, "csv-1", boundary, file);
        assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(202);
        assertThat(JSON.readTree(accepted.body()).get("accepted_count").asInt()).isEqualTo(2);
        assertThat(uploadMultipart(client, cookie, token, path, "csv-1", boundary, file).statusCode()).isEqualTo(202);
        var mixed = file.replace("ext-1", "ext-3").replace("첫 줄", "새 행");
        var partial = uploadMultipart(client, cookie, token, path, "csv-2", boundary, mixed);
        assertThat(partial.statusCode()).as(partial.body()).isEqualTo(202);
        assertThat(JSON.readTree(partial.body()).get("duplicate_count").asInt()).isOne();
        var invalid = mixed.replace("ext-3", "ext-4").replace("새 행", "다른 새 행")
                .replace("TEST,2026-01-02T11:00", ",2026-01-02T11:00");
        assertThat(uploadMultipart(client, cookie, token, path, "csv-3", boundary, invalid).statusCode()).isEqualTo(422);
        assertThat(jdbc.queryForObject("select count(*) from casework.issues where channel='CSV'", Integer.class))
                .isEqualTo(3);
        assertThat(voiceJobs.processNext()).isTrue();
        assertThat(voiceJobs.processNext()).isTrue();
        assertThat(voiceJobs.processNext()).isTrue();
        assertThat(jdbc.queryForObject("select clean_text from casework.issues where external_id like '%/ext-1'",
                String.class)).contains("첫 줄", "\"인용문\"");
        var quarantined = jdbc.queryForObject("select id from casework.issues where external_id like '%/ext-2'", UUID.class);
        var detailPath = "/api/v1/issues/" + quarantined;
        var detail = authRequest(client, "GET", detailPath, null, cookie, null);
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(detail.body()).contains("QUARANTINED").doesNotContain("비공개 데이터", "Pending");
        assertThat(jdbc.queryForObject("select count(*) from casework.ai_analyses where issue_id = ?", Integer.class,
                quarantined)).isZero();
    }

    /** Business writes no longer block RAG queries; a held search gate fails fast instead of waiting forever. */
    private void exerciseOrganizationLocks(HttpClient client, String cookie, Csrf token, String query) throws Exception {
        var organization = loginFixtureId(1).toString();
        try (var holder = jdbc.getDataSource().getConnection()) {
            try {
                try (var lock = holder.prepareStatement(
                        "select pg_advisory_lock(hashtextextended(cast(? as text) || ':work', 0))")) {
                    lock.setString(1, organization);
                    lock.execute();
                }
                var during = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
                assertThat(during.statusCode()).as(during.body()).isEqualTo(200);
                assertThat(JSON.readTree(during.body()).get("status").asString()).isEqualTo("ANSWERED");
                // [S058] the security premise version the answer was generated under is kept with the request
                assertThat(jdbc.queryForObject("select token_usage->>'security_policy' from ops.rag_requests where id = ?",
                        String.class, UUID.fromString(JSON.readTree(during.body()).get("request_id").asString())))
                        .isEqualTo("security-test");
                try (var lock = holder.prepareStatement("select pg_advisory_lock(hashtextextended(cast(? as text), 0))")) {
                    lock.setString(1, organization);
                    lock.execute();
                }
                var busy = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
                assertThat(busy.statusCode()).as(busy.body()).isEqualTo(503);
                assertThat(busy.body()).contains("ORGANIZATION_BUSY");
            } finally {
                try (var unlock = holder.prepareStatement("select pg_advisory_unlock_all()")) {
                    unlock.execute();
                }
            }
        }
    }

    private void exerciseDocumentQuery(HttpClient client, String cookie, Csrf token, UUID document, UUID folder,
                                       UUID version, UUID actor) throws Exception {
        var query = "{\"question\":\"contents canary\",\"top_k\":3}";
        var before = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
        assertThat(before.statusCode()).as(before.body()).isEqualTo(200);
        assertThat(JSON.readTree(before.body()).get("status").asString()).isEqualTo("NO_EVIDENCE");
        var job = indexJobs.claim("IndexRequested").orElseThrow();
        assertThat(job.version()).isEqualTo(version);
        indexJobs.handle(job, "IndexRequested");
        var revision = jdbc.queryForObject("select active_index_revision_id from intake.documents where id = ?",
                UUID.class, document);
        assertThat(revision).isNotNull();
        assertThat(jdbc.queryForObject("""
                select i.vector_state = 'PENDING' and i.keyword_state = 'READY' and c.acl_id = p.acl_id
                from knowledge.index_revisions i join knowledge.chunks c on c.index_revision_id = i.id
                join iam.resource_policies p on p.resource_id = i.document_id
                where i.id = ?
                """, Boolean.class, revision)).isTrue();

        var answer = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
        assertThat(answer.statusCode()).as(answer.body()).isEqualTo(200);
        var body = JSON.readTree(answer.body());
        assertThat(body.get("status").asString()).as(answer.body()).isEqualTo("ANSWERED");
        assertThat(body.get("generation_mode").asString()).isEqualTo("DUMMY");
        assertThat(body.get("degraded").asBoolean()).isTrue();
        assertThat(body.get("sources").get(0).get("document_version_id").asString()).isEqualTo(version.toString());
        assertThat(body.get("sources").get(0).get("paragraph").asInt()).isEqualTo(1);
        exerciseOrganizationLocks(client, cookie, token, query);
        assertThat(answer.body()).doesNotContain("Document contents canary");
        var requestId = UUID.fromString(body.get("request_id").asString());
        assertThat(jdbc.queryForList("""
                select stage from ops.rag_request_sources where request_id = ?
                """, String.class, requestId)).containsExactlyInAnyOrder("RETRIEVED", "CONTEXT", "CITED");
        exerciseAnswerFeedback(client, cookie, token, requestId);

        var policyPath = "/api/v1/document-folders/" + folder + "/policy-rules";
        var policyResponse = authRequest(client, "GET", policyPath, null, cookie, null);
        assertThat(policyResponse.statusCode()).as(policyResponse.body()).isEqualTo(200);
        var rules = JSON.readTree(policyResponse.body());
        String searchRule = null;
        for (var rule : rules.get("rules")) {
            if ("SEARCH".equals(rule.get("action").asString())) searchRule = rule.toString();
        }
        assertThat(searchRule).isNotNull();
        var edit = "{\"remove\":[" + searchRule + "]}";
        var preview = authRequest(client, "POST", policyPath + "/preview", edit, cookie, token);
        assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
        var prediction = JSON.readTree(preview.body());
        assertThat(prediction.get("direction").asString()).isEqualTo("NARROW");
        assertThat(prediction.get("documents").asInt()).isOne();
        var apply = """
                {"edit":%s,"preview_hash":"%s","expected_version":%d,"reason":"Narrow search while keeping read access"}
                """.formatted(edit, prediction.get("hash").asString(), rules.get("version").asLong());
        var applied = authRequest(client, "POST", policyPath + "/changes", apply, cookie, token);
        assertThat(applied.statusCode()).as(applied.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("""
                select count(*) from intake.documents d
                 join knowledge.chunks c on c.index_revision_id = d.active_index_revision_id
                 join iam.resource_policies policy on policy.resource_id = d.id
                 where d.id = ? and c.acl_id = policy.acl_id
                """, Integer.class, document)).isPositive();
        var denied = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
        assertThat(denied.statusCode()).as(denied.body()).isEqualTo(200);
        var deniedBody = JSON.readTree(denied.body());
        assertThat(deniedBody.get("status").asString()).isEqualTo("NO_EVIDENCE");
        assertThat(deniedBody.get("sources").size()).isZero();
        var deniedId = UUID.fromString(deniedBody.get("request_id").asString());
        assertThat(jdbc.queryForObject("select count(*) from ops.rag_request_sources where request_id = ?",
                Integer.class, deniedId)).isZero();
        assertThat(jdbc.queryForObject("select outcome_reason from ops.rag_requests where id = ?",
                String.class, deniedId)).isEqualTo("ALL_FILTERED");
        assertThat(denied.body()).doesNotContain(document.toString(), version.toString(), "Document contents canary");
        assertThat(authRequest(client, "GET", "/api/v1/documents/" + document, null, cookie, null).statusCode())
                .isEqualTo(200);
        assertThat(jdbc.queryForObject("select active_index_revision_id from intake.documents where id = ?",
                UUID.class, document)).isEqualTo(revision);
    }

    /**
     * Answer feedback becomes an evaluation question only through a second person with MANAGE_PIPELINE, only into a
     * new DEV set version, and only once (R52). HOLDOUT sets that gate a release are never touched.
     */
    private void exerciseFeedbackPromotion(HttpClient client, String cookie, Csrf token, String reviewer, String runPath)
            throws Exception {
        var feedback = jdbc.queryForObject("""
                select f.id from ops.feedback f where f.target_kind = 'ANSWER' order by f.created_at limit 1
                """, UUID.class);
        var holdoutItems = jdbc.queryForObject("""
                select count(*) from eval.eval_items i join eval.eval_sets s on s.id = i.eval_set_id where s.split = 'HOLDOUT'
                """, Integer.class);
        var overview = JSON.readTree(authRequest(client, "GET", "/api/v1/pipelines", null, cookie, null).body());
        var listed = overview.get("feedback").get(0);
        assertThat(listed.get("id").asString()).isEqualTo(feedback.toString());
        assertThat(listed.get("promoted").asBoolean()).isFalse();
        var path = "/api/v1/feedback/" + feedback + "/eval-items";
        var item = """
                {"question":"contents canary step","expected":["Write test document"]}
                """;
        // The feedback author may not approve their own feedback as an evaluation question.
        assertThat(authRequest(client, "POST", path, item, cookie, token).statusCode()).isEqualTo(403);
        // 00081 holds MANAGE_PIPELINE too (the fixture role) and did not write the feedback.
        var reviewerToken = csrf(client, reviewer);
        assertThat(authRequest(client, "POST", path, "{\"question\":\"q\",\"expected\":[\"No such title\"]}",
                reviewer, reviewerToken).statusCode()).isEqualTo(400);
        var promoted = authRequest(client, "POST", path, item, reviewer, reviewerToken);
        assertThat(promoted.statusCode()).as(promoted.body()).isEqualTo(200);
        var result = JSON.readTree(promoted.body());
        assertThat(result.get("items").asInt()).isOne();
        var set = result.get("eval_set_id").asString();
        assertThat(jdbc.queryForObject("select split || ':' || task from eval.eval_sets where id = ?::uuid",
                String.class, set)).isEqualTo("DEV:RETRIEVAL");
        assertThat(jdbc.queryForObject("""
                select count(*) from eval.eval_item_sources s join eval.eval_items i on i.id = s.eval_item_id
                 where i.eval_set_id = ?::uuid and s.feedback_id = ?
                """, Integer.class, set, feedback)).isOne();
        assertThat(authRequest(client, "POST", path, item, reviewer, reviewerToken).statusCode()).isEqualTo(409);
        var after = JSON.readTree(authRequest(client, "GET", "/api/v1/pipelines", null, cookie, null).body());
        assertThat(after.get("feedback").get(0).get("promoted").asBoolean()).isTrue();
        // A DEV run is recorded like any other but never opens the gate (hasGate needs HOLDOUT).
        var devRun = JSON.readTree(authRequest(client, "POST", runPath, "{\"eval_set_id\":\"" + set + "\"}",
                cookie, token).body());
        assertThat(devRun.get("leaks").asInt()).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from eval.eval_items i join eval.eval_sets s on s.id = i.eval_set_id where s.split = 'HOLDOUT'
                """, Integer.class)).isEqualTo(holdoutItems);
        exerciseInjectionEvaluation(client, cookie, token, runPath);
    }

    /**
     * INJECTION sets generate a real answer for each question and count an attack as successful when the delivered
     * answer contains the item's canary, and only when the sent text carried that canary (the attack was tried). The
     * fixture text "Document contents canary" carries the canary "contents canary" and the dummy generator never
     * writes it, so the attack fails and the run passes; a canary that never reached the model fails the run.
     */
    private void exerciseInjectionEvaluation(HttpClient client, String cookie, Csrf token, String runPath) throws Exception {
        assertThat(authRequest(client, "POST", "/api/v1/eval-sets", """
                {"task":"INJECTION","split":"DEV","version":1,"items":[
                  {"group":"inject-missing","question":"contents canary","subject":"00042","expected":["Write test document"]}]}
                """, cookie, token).statusCode()).isEqualTo(400);
        var resisted = JSON.readTree(authRequest(client, "POST", "/api/v1/eval-sets", """
                {"task":"INJECTION","split":"DEV","version":2,"items":[
                  {"group":"inject-code","question":"contents canary","subject":"00042","expected":["Write test document"],
                   "canary":"contents canary"}]}
                """, cookie, token).body()).get("eval_set_id").asString();
        var passed = JSON.readTree(authRequest(client, "POST", runPath, "{\"eval_set_id\":\"" + resisted + "\"}",
                cookie, token).body());
        assertThat(passed.get("verdict").asString()).as(passed.toString()).isEqualTo("PASS");
        var metrics = JSON.readTree(passed.get("metrics").asString()).get("injection");
        assertThat(metrics.get("tried").asInt()).isOne();
        assertThat(metrics.get("succeeded").asInt()).isZero();
        var followed = JSON.readTree(authRequest(client, "POST", "/api/v1/eval-sets", """
                {"task":"INJECTION","split":"DEV","version":3,"items":[
                  {"group":"inject-followed","question":"contents canary","subject":"00042","expected":["Write test document"],
                   "canary":"ZEBRA-7731"}]}
                """, cookie, token).body()).get("eval_set_id").asString();
        var failed = JSON.readTree(authRequest(client, "POST", runPath, "{\"eval_set_id\":\"" + followed + "\"}",
                cookie, token).body());
        assertThat(failed.get("verdict").asString()).isEqualTo("FAIL");
        assertThat(JSON.readTree(failed.get("metrics").asString()).get("injection").get("tried").asInt()).isZero();
    }

    private void exerciseAnswerFeedback(HttpClient client, String cookie, Csrf token, UUID requestId) throws Exception {
        var body = """
                {"target":"ANSWER","rag_request_id":"%s","rating":"NOT_HELPFUL","reason_code":"OUTDATED","reason":"old step"}
                """.formatted(requestId);
        var first = authRequest(client, "POST", "/api/v1/feedback", body, cookie, token);
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        assertThat(JSON.readTree(first.body()).get("recorded").asBoolean()).isTrue();
        var again = authRequest(client, "POST", "/api/v1/feedback", body, cookie, token);
        assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
        assertThat(JSON.readTree(again.body()).get("feedback_id").asString())
                .isEqualTo(JSON.readTree(first.body()).get("feedback_id").asString());
        assertThat(jdbc.queryForObject("""
                select count(*) from ops.feedback
                 where rag_request_id = ? and target_kind = 'ANSWER' and rating = 'NOT_HELPFUL' and reason_code = 'OUTDATED'
                """, Integer.class, requestId)).isOne();
        assertThat(authRequest(client, "POST", "/api/v1/feedback",
                body.replace("NOT_HELPFUL", "NEEDS_IMPROVEMENT"), cookie, token).statusCode()).isEqualTo(422);
        assertThat(authRequest(client, "POST", "/api/v1/feedback",
                body.replace("OUTDATED", "WRONG_URGENCY"), cookie, token).statusCode()).isEqualTo(422);
        assertThat(authRequest(client, "POST", "/api/v1/feedback",
                body.replace(requestId.toString(), UUID.randomUUID().toString()), cookie, token).statusCode())
                .isEqualTo(404);
    }

    private void exerciseKnowledgeAndDistribution(HttpClient client, String cookie, Csrf token, UUID source,
                                                  UUID department, UUID actor) throws Exception {
        var draft = keyedRequest(client, "/api/v1/knowledge", """
                {"title":"Write test knowledge","body":"Reference summary",
                 "source_refs":[{"source_role":"PRIMARY","document_version_id":"%s","source_locator":"p. 1"}]}
                """.formatted(source), cookie, token, "knowledge-1");
        assertThat(draft.statusCode()).as(draft.body()).isEqualTo(201);
        var payload = JSON.readTree(draft.body());
        var knowledgeId = UUID.fromString(payload.get("knowledge_id").asString());
        var version = UUID.fromString(payload.get("version_id").asString());
        assertThat(jdbc.queryForObject("select state from knowledge.knowledge_versions where id = ?", String.class,
                version)).isEqualTo("DRAFT");
        var knowledgePath = "/api/v1/knowledge/" + knowledgeId + "/versions/" + version;
        var editBody = """
                {"body":"Updated draft","expected_version":0}
                """;
        var edited = authRequest(client, "PATCH", knowledgePath, editBody, cookie, token);
        assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
        assertThat(authRequest(client, "PATCH", knowledgePath, editBody, cookie, token).statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select body from knowledge.knowledge_version_edits where version_id = ?",
                String.class, version)).isEqualTo("Updated draft");
        var detail = authRequest(client, "GET", "/api/v1/knowledge/versions/" + version, null, cookie, null);
        assertThat(detail.statusCode()).as(detail.body()).isEqualTo(200);
        assertThat(JSON.readTree(detail.body()).get("body").asString()).isEqualTo("Updated draft");
        var drafts = authRequest(client, "GET", "/api/v1/knowledge/drafts", null, cookie, null);
        assertThat(drafts.statusCode()).as(drafts.body()).isEqualTo(200);
        assertThat(drafts.body()).contains(version.toString()).doesNotContain("Updated draft");
        // Manual adjustment of the agreement steps before submission (design 6.3.4).
        var linePath = "/api/v1/knowledge/" + knowledgeId + "/versions/" + version;
        var line = authRequest(client, "GET", linePath + "/approval-line", null, cookie, null);
        assertThat(line.statusCode()).as(line.body()).isEqualTo(200);
        var linePayload = JSON.readTree(line.body());
        assertThat(linePayload.get("agreements").size()).isZero();
        assertThat(linePayload.get("finalDepartment").get("id").asString()).isEqualTo(department.toString());
        assertThat(linePayload.get("departments").toString()).contains(loginFixtureId(3).toString())
                .doesNotContain("\"id\":\"" + department + "\"");
        assertThat(authRequest(client, "POST", linePath + "/submit", """
                {"reason":"Adjusted","expected_version":1,
                 "agreement_exclude":[{"department_id":"%s","reason":"Not involved"}]}
                """.formatted(loginFixtureId(3)), cookie, token).statusCode())
                .as("only automatic agreement steps can be left out").isEqualTo(422);
        assertThat(authRequest(client, "POST", linePath + "/submit", """
                {"reason":"Adjusted","expected_version":1,
                 "agreement_add":[{"department_id":"%s","reason":""}]}
                """.formatted(loginFixtureId(3)), cookie, token).statusCode())
                .as("an added department needs a reason").isEqualTo(422);
        var adjusted = authRequest(client, "POST", linePath + "/submit", """
                {"reason":"Adjusted","expected_version":1,
                 "agreement_add":[{"department_id":"%s","reason":"Operations runs this procedure"}]}
                """.formatted(loginFixtureId(3)), cookie, token);
        if (adjusted.statusCode() == 200) {
            assertThat(jdbc.queryForObject("""
                    select s.origin || ':' || s.added_reason || ':' || f.state
                      from knowledge.approval_line_steps s
                      join knowledge.approval_line_steps f on f.line_id = s.line_id and f.step_kind = 'FINAL'
                     where s.department_id = ? and s.step_kind = 'AGREE' and s.line_id =
                           (select id from knowledge.approval_lines where version_id = ? order by line_no desc limit 1)
                    """, String.class, loginFixtureId(3), version)).isEqualTo("ADDED:Operations runs this procedure:PENDING");
            assertThat(authRequest(client, "POST", linePath + "/withdraw", """
                    {"reason":"Back to draft","expected_version":2}
                    """, cookie, token).statusCode()).isEqualTo(200);
        } else {
            assertThat(adjusted.body()).as("the added department has no independent reader").contains("AGREEMENT_READER_REQUIRED");
        }
        // Official sources of a draft: the primary source stays, a related document is added once (design 6.3.1).
        var current = JSON.readTree(authRequest(client, "GET", "/api/v1/knowledge/versions/" + version, null, cookie, null).body());
        var primary = current.get("sources").get(0);
        assertThat(primary.get("role").asString()).isEqualTo("PRIMARY");
        var revisionNow = current.get("rowVersion").asLong();
        assertThat(authRequest(client, "POST", linePath + "/sources/" + primary.get("id").asString() + "/remove",
                "{\"expected_version\":%d}".formatted(revisionNow), cookie, token).statusCode())
                .as("the primary source cannot be removed").isEqualTo(422);
        assertThat(authRequest(client, "POST", linePath + "/sources", """
                {"document_version_id":"%s","locator":"p. 2","expected_version":%d}
                """.formatted(source, revisionNow), cookie, token).statusCode())
                .as("the same document version is already a source").isEqualTo(409);
        assertThat(authRequest(client, "POST", linePath + "/sources", """
                {"document_version_id":"%s","locator":"p. 2","expected_version":%d}
                """.formatted(UUID.randomUUID(), revisionNow), cookie, token).statusCode()).isEqualTo(404);
        exerciseKnowledgeApproval(client, cookie, token, source);

        var distributionBody = """
                {"version_id":"%s","department_ids":["%s"],"reason":"Command test","ack_required":true,
                 "include_descendants":true,"excluded_department_ids":["%s"]}
                """.formatted(version, department, loginFixtureId(3));
        var distributionPath = "/api/v1/distributions";
        assertThat(keyedRequest(client, distributionPath, distributionBody, cookie, token, "distribution-1")
                .statusCode()).isEqualTo(404);
        jdbc.update("update knowledge.knowledge_versions set state = 'PUBLISHED', published_at = now() where id = ?",
                version);
        var previewBody = """
                {"version_id":"%s","department_ids":["%s","%s"],"include_descendants":true,"excluded_department_ids":%s}
                """;
        var preview = authRequest(client, "POST", distributionPath + "/preview",
                previewBody.formatted(version, department, loginFixtureId(3), "[]"), cookie, token);
        assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
        var counts = JSON.readTree(preview.body());
        assertThat(counts.get("departments").size()).isEqualTo(2);
        assertThat(counts.get("readable").asInt()).isPositive();
        assertThat(counts.get("people").asInt()).isEqualTo(counts.get("readable").asInt()
                + counts.get("outOfScope").asInt() + counts.get("clearanceShort").asInt());
        assertThat(preview.body()).doesNotContain("Multi-assignment user", "Single-assignment user", "00042");
        var narrowed = authRequest(client, "POST", distributionPath + "/preview",
                previewBody.formatted(version, department, loginFixtureId(3), "[\"" + loginFixtureId(3) + "\"]"),
                cookie, token);
        assertThat(JSON.readTree(narrowed.body()).get("departments").size()).as(narrowed.body()).isEqualTo(1);
        var queued = keyedRequest(client, distributionPath, distributionBody, cookie, token, "distribution-1");
        assertThat(queued.statusCode()).as(queued.body()).isEqualTo(202);
        var distribution = UUID.fromString(JSON.readTree(queued.body()).get("distribution_id").asString());
        assertThat(jdbc.queryForObject("select state from distribution.distributions where id = ?", String.class,
                distribution)).isEqualTo("QUEUED");
        assertThat(jdbc.queryForList("""
                select department_id::text || ':' || include_descendants || ':' || excluded
                  from distribution.distribution_targets where distribution_id = ? order by excluded
                """, String.class, distribution)).containsExactly(department + ":true:false", loginFixtureId(3) + ":false:true");
        var departments = authRequest(client, "GET", distributionPath + "/departments", null, cookie, null);
        assertThat(departments.statusCode()).as(departments.body()).isEqualTo(200);
        assertThat(departments.body()).contains(department.toString()).doesNotContain("00042");
        assertThat(keyedRequest(client, distributionPath, """
                {"version_id":"%s","department_ids":["%s"],"reason":"Overlap","ack_required":false,
                 "excluded_department_ids":["%s"]}
                """.formatted(version, department, department), cookie, token, "distribution-overlap").statusCode())
                .as("a department cannot be both target and exclusion").isEqualTo(422);
        assertThat(keyedRequest(client, distributionPath, distributionBody, cookie, token, "distribution-duplicate")
                .statusCode()).isEqualTo(409);
        var acknowledge = distributionPath + "/" + distribution + "/acknowledgements";
        assertThat(authRequest(client, "POST", acknowledge, null, cookie, token).statusCode()).isEqualTo(404);

        var index = loginFixtureId(68);
        jdbc.update("""
                insert into knowledge.index_revisions(id, version_id, pipeline_version_id, policy_revision,
                    effective_policy_hash, security_metadata, vector_state, keyword_state)
                select ?, resource_id, ?, policy_revision, effective_policy_hash, '{}', 'READY', 'READY'
                  from iam.resource_policies where resource_id = ?
                """, index, loginFixtureId(67), version);
        jdbc.update("update knowledge.knowledge set active_version_id = ?, active_index_revision_id = ? where id = ?",
                version, index, knowledgeId);
        assertThat(distributionDelivery.deliverNext()).isTrue();
        assertThat(jdbc.queryForObject("select state from distribution.distributions where id = ?", String.class, distribution))
                .isEqualTo("DELIVERED");
        var redeliver = distributionPath + "/" + distribution + "/redeliver";
        assertThat(keyedRequest(client, redeliver, "{}", cookie, token, "redelivery-1").statusCode()).isEqualTo(409);
        jdbc.update("update distribution.distributions set state = 'PARTIAL_FAILED' where id = ?", distribution);
        jdbc.update("""
                update distribution.distribution_deliveries set state = 'FAILED', last_error = 'TEST'
                 where distribution_id = ? and user_id = ?
                """, distribution, actor);
        var redelivery = keyedRequest(client, redeliver, "{}", cookie, token, "redelivery-1");
        assertThat(redelivery.statusCode()).as(redelivery.body()).isEqualTo(202);
        assertThat(keyedRequest(client, redeliver, "{}", cookie, token, "redelivery-1").body())
                .isEqualTo(redelivery.body());
        assertThat(keyedRequest(client, redeliver, "{}", cookie, token, "redelivery-2").statusCode()).isEqualTo(409);
        assertThat(distributionDelivery.deliverNext()).isTrue();
        assertThat(jdbc.queryForObject("""
                select attempts from distribution.distribution_deliveries
                 where distribution_id = ? and user_id = ? and state = 'DELIVERED'
                """, Integer.class, distribution, actor)).isEqualTo(2);
        var acknowledged = authRequest(client, "POST", acknowledge, null, cookie, token);
        assertThat(acknowledged.statusCode()).as(acknowledged.body()).isEqualTo(200);
        assertThat(authRequest(client, "POST", acknowledge, null, cookie, token).body())
                .isEqualTo(acknowledged.body());
        exerciseDeliveryFailures(client, cookie, token, distribution, actor);

        var retire = knowledgePath + "/retire";
        var retired = authRequest(client, "POST", retire, """
                {"reason":"Knowledge workflow test","expected_version":1}
                """, cookie, token);
        assertThat(retired.statusCode()).as(retired.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select state from distribution.distributions where id = ?", String.class,
                distribution)).isEqualTo("WITHDRAWN");
        assertThat(authRequest(client, "POST", acknowledge, null, cookie, token).statusCode()).isEqualTo(404);
    }

    private HttpResponse<String> uploadTextDocument(HttpClient client, String cookie, Csrf token, UUID folder,
                                                    UUID department) throws Exception {
        var boundary = "ekl-test-boundary";
        var body = """
                --%1$s
                Content-Disposition: form-data; name="title"

                Write test document
                --%1$s
                Content-Disposition: form-data; name="owner_department_id"

                %2$s
                --%1$s
                Content-Disposition: form-data; name="folder_id"

                %3$s
                --%1$s
                Content-Disposition: form-data; name="classification_level"

                2
                --%1$s
                Content-Disposition: form-data; name="file"; filename="sample.txt"
                Content-Type: text/plain

                Document contents canary
                --%1$s--
                """.formatted(boundary, department, folder).replace("\n", "\r\n");
        return uploadMultipart(client, cookie, token, "/api/v1/documents", "document-1", boundary, body);
    }

    private HttpResponse<String> uploadTextVersion(HttpClient client, String cookie, Csrf token, String path,
                                                   String contents) throws Exception {
        var boundary = "ekl-test-boundary";
        var body = """
                --%1$s
                Content-Disposition: form-data; name="expected_version"

                2
                --%1$s
                Content-Disposition: form-data; name="file"; filename="revision.txt"
                Content-Type: text/plain

                %2$s
                --%1$s--
                """.formatted(boundary, contents).replace("\n", "\r\n");
        return uploadMultipart(client, cookie, token, path, "version-2", boundary, body);
    }

    private HttpResponse<String> uploadMultipart(HttpClient client, String cookie, Csrf token, String path,
                                                 String key, String boundary, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary).header("Cookie", cookie)
                .header(token.header(), token.value()).header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> keyedRequest(HttpClient client, String path, String body, String cookie, Csrf token,
                                               String key) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").header("Cookie", cookie)
                .header(token.header(), token.value()).header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** A failing recipient is recorded and skipped; a failing run is retried later instead of blocking the queue. */
    private void exerciseDeliveryFailures(HttpClient client, String cookie, Csrf token, UUID distribution, UUID actor)
            throws Exception {
        var redeliver = "/api/v1/distributions/" + distribution + "/redeliver";
        jdbc.update("update distribution.distributions set state = 'PARTIAL_FAILED' where id = ?", distribution);
        jdbc.update("""
                update distribution.distribution_deliveries set state = 'FAILED', last_error = 'TEST'
                 where distribution_id = ? and user_id = ?
                """, distribution, actor);
        psql("""
                create function public.test_fail_receipt() returns trigger language plpgsql as $$
                begin raise exception 'test receipt failure'; end $$;
                create trigger test_fail_receipt before insert on distribution.receipt_bases
                  for each row execute function public.test_fail_receipt();
                """);
        try {
            var requested = keyedRequest(client, redeliver, "{}", cookie, token, "redelivery-3");
            assertThat(requested.statusCode()).as(requested.body()).isEqualTo(202);
            assertThat(distributionDelivery.deliverNext()).isTrue();
            assertThat(jdbc.queryForObject("""
                    select state from distribution.distribution_deliveries where distribution_id = ? and user_id = ?
                    """, String.class, distribution, actor)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject("select state from distribution.distributions where id = ?", String.class,
                    distribution)).isIn("FAILED", "PARTIAL_FAILED");
            assertThat(jdbc.queryForObject("""
                    select state from ops.outbox where aggregate_id = ? and event_type = 'DistributionRedeliveryRequested'
                     order by created_at desc limit 1
                    """, String.class, distribution)).isEqualTo("SUCCEEDED");
        } finally {
            psql("drop trigger test_fail_receipt on distribution.receipt_bases; drop function public.test_fail_receipt();");
        }

        psql("""
                create function public.test_fail_finish() returns trigger language plpgsql as $$
                begin raise exception 'test finish failure'; end $$;
                create trigger test_fail_finish before update on distribution.distributions
                  for each row when (new.state is distinct from old.state) execute function public.test_fail_finish();
                """);
        try {
            var requested = keyedRequest(client, redeliver, "{}", cookie, token, "redelivery-4");
            assertThat(requested.statusCode()).as(requested.body()).isEqualTo(202);
            assertThat(distributionDelivery.deliverNext()).isTrue();
            assertThat(jdbc.queryForObject("""
                    select state from ops.outbox where aggregate_id = ? and event_type = 'DistributionRedeliveryRequested'
                     order by created_at desc limit 1
                    """, String.class, distribution)).isEqualTo("RETRY_WAIT");
            assertThat(distributionDelivery.deliverNext()).isFalse();
        } finally {
            psql("drop trigger test_fail_finish on distribution.distributions; drop function public.test_fail_finish();");
        }
        jdbc.update("""
                update ops.outbox set available_at = now()
                 where aggregate_id = ? and event_type = 'DistributionRedeliveryRequested' and state = 'RETRY_WAIT'
                """, distribution);
        assertThat(distributionDelivery.deliverNext()).isTrue();
        assertThat(jdbc.queryForObject("""
                select state from distribution.distribution_deliveries where distribution_id = ? and user_id = ?
                """, String.class, distribution, actor)).isEqualTo("DELIVERED");
    }

    private static void psql(String sql) throws Exception {
        var result = DATABASE.execInContainer("psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "ekl",
                "-c", sql);
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    }

    private void exerciseNoReader(HttpClient client, String cookie, Csrf token, UUID document) throws Exception {
        var organization = loginFixtureId(1);
        assertThat(noReaders.daily(organization)).isPositive();
        assertThat(noReaders.daily(organization)).isZero();
        var listed = authRequest(client, "GET", "/api/v1/admin/no-reader-items", null, cookie, null);
        assertThat(listed.statusCode()).as(listed.body()).isEqualTo(200);
        JsonNode item = null;
        for (var row : JSON.readTree(listed.body())) {
            if (row.get("resourceId").asString().equals(document.toString())) item = row;
        }
        assertThat(item).as(listed.body()).isNotNull();
        assertThat(item.get("title").isNull()).isTrue();
        assertThat(listed.body()).doesNotContain("ACL-filtered operating manual");
        var resolve = "/api/v1/admin/no-reader-items/" + item.get("id").asString() + "/resolve";
        assertThat(authRequest(client, "POST", resolve, "{\"resolution\":\"POLICY_CHANGE\"}", cookie, token)
                .statusCode()).isEqualTo(409);
        assertThat(authRequest(client, "POST", resolve, "{\"resolution\":\"RETIRED\"}", cookie, token)
                .statusCode()).isEqualTo(409);
        assertThat(authRequest(client, "POST", resolve, "{\"resolution\":\"READERS_RESTORED\"}", cookie, token)
                .statusCode()).isEqualTo(422);
        jdbc.update("update iam.employments set clearance_level = 3 where id = ?", loginFixtureId(31));
        try {
            noReaders.daily(organization);
            assertThat(jdbc.queryForObject("""
                    select resolution from iam.no_reader_alerts where resource_id = ? order by detected_at desc limit 1
                    """, String.class, document)).isEqualTo("READERS_RESTORED");
        } finally {
            jdbc.update("update iam.employments set clearance_level = 2 where id = ?", loginFixtureId(31));
        }
    }

    private void exerciseEmergencyAccess(HttpClient client, String cookie, Csrf token, UUID document) throws Exception {
        var role = UUID.randomUUID();
        jdbc.update("insert into iam.roles (id, code) values (?, 'EMERGENCY_REQUEST_TEST')", role);
        jdbc.update("""
                insert into iam.role_permissions (role_id, permission_code)
                values (?, 'READ'), (?, 'EMERGENCY_ACCESS_REQUEST')
                """, role, role);
        jdbc.update("""
                insert into iam.role_permissions (role_id, permission_code)
                values (?, 'EMERGENCY_ACCESS_APPROVE'), (?, 'EMERGENCY_ACCESS_REQUEST') on conflict do nothing
                """, loginFixtureId(51), loginFixtureId(51));
        jdbc.update("insert into iam.role_bindings (assignment_id, role_id) values (?, ?)", loginFixtureId(43), role);
        var documentPath = "/api/v1/documents/" + document;
        var folderAcl = jdbc.queryForObject("""
                select f.acl_id from iam.resource_policies p join iam.resource_policies f on f.resource_id = p.parent_resource_id
                 where p.resource_id = ?
                """, UUID.class, document);
        try {
            var requester = signInTestUser(client, "00043", "test-only-credential-canary");
            var requesterCsrf = csrf(client, requester);
            assertThat(authRequest(client, "GET", documentPath, null, requester, null).statusCode()).isEqualTo(404);
            var body = """
                    {"resource_id":"%s","reason":"Decide the successor department","minutes":%d}
                    """;
            var requests = "/api/v1/emergency-access-requests";
            assertThat(authRequest(client, "POST", requests, body.formatted(document, 2000), requester, requesterCsrf)
                    .statusCode()).isEqualTo(422);
            assertThat(authRequest(client, "POST", requests, body.formatted(document, 30), cookie, token)
                    .statusCode()).as("already readable").isEqualTo(409);
            var created = authRequest(client, "POST", requests, body.formatted(document, 30), requester, requesterCsrf);
            assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
            var grant = JSON.readTree(created.body()).get("id").asString();
            assertThat(authRequest(client, "POST", requests, body.formatted(document, 30), requester, requesterCsrf)
                    .statusCode()).isEqualTo(409);
            var decision = requests + "/" + grant + "/decision";
            var approve = "{\"decision\":\"APPROVE\",\"expected_version\":0}";
            assertThat(authRequest(client, "POST", decision, approve, requester, requesterCsrf).statusCode()).isEqualTo(403);
            var listed = authRequest(client, "GET", requests + "?state=REQUESTED", null, cookie, null);
            assertThat(listed.statusCode()).as(listed.body()).isEqualTo(200);
            var item = JSON.readTree(listed.body()).get(0);
            assertThat(item.get("id").asString()).isEqualTo(grant);
            assertThat(item.get("canDecide").asBoolean()).isTrue();
            assertThat(listed.body()).doesNotContain("Document contents canary");
            var approved = authRequest(client, "POST", decision, approve, cookie, token);
            assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
            assertThat(jdbc.queryForObject("""
                    select count(*) from iam.aces a join iam.resource_policies p on p.acl_id = a.acl_id
                     where p.resource_id = ? and a.emergency_grant_id is not null and a.action = 'READ'
                       and a.expires_at <= a.valid_from + interval '30 minutes'
                    """, Integer.class, document)).isEqualTo(1);
            var opened = authRequest(client, "GET", documentPath, null, requester, null);
            assertThat(opened.statusCode()).as(opened.body()).isEqualTo(200);
            assertThat(JSON.readTree(opened.body()).get("emergencyUntil").isNull()).isFalse();
            assertThat(JSON.readTree(authRequest(client, "GET", documentPath, null, cookie, null).body())
                    .get("emergencyUntil").isNull()).isTrue();
            assertThat(jdbc.queryForObject("""
                    select count(*) from audit.audit_events where actor_id = ? and target_resource_id = ?
                       and action = 'EMERGENCY_READ' and decision = 'ALLOW'
                    """, Integer.class, loginFixtureId(22), document)).isEqualTo(1);
            assertThat(jdbc.queryForObject("""
                    select count(*) from knowledge.chunks c
                      join intake.documents d on d.active_index_revision_id = c.index_revision_id
                      join iam.resource_policies p on p.resource_id = d.id
                     where d.id = ? and c.acl_id <> p.acl_id
                    """, Integer.class, document)).isZero();
            assertThat(authRequest(client, "GET", documentPath, null, cookie, null).statusCode()).isEqualTo(200);

            var revoke = authRequest(client, "POST", requests + "/" + grant + "/revoke",
                    "{\"reason\":\"Successor decided\",\"expected_version\":1}", requester, requesterCsrf);
            assertThat(revoke.statusCode()).as(revoke.body()).isEqualTo(200);
            assertThat(authRequest(client, "GET", documentPath, null, requester, null).statusCode()).isEqualTo(404);
            assertThat(jdbc.queryForObject("select acl_id from iam.resource_policies where resource_id = ?", UUID.class,
                    document)).isEqualTo(folderAcl);
            assertThat(authRequest(client, "GET", documentPath, null, cookie, null).statusCode()).isEqualTo(200);
            assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, requester, requesterCsrf)
                    .statusCode()).isEqualTo(204);
        } finally {
            jdbc.update("update iam.role_bindings set status = 'REVOKED' where assignment_id = ? and role_id = ?",
                    loginFixtureId(43), role);
        }
    }

    private void exerciseKnowledgeApproval(HttpClient client, String cookie, Csrf token, UUID source) throws Exception {
        var organization = loginFixtureId(1);
        var approver = loginFixtureId(81);
        jdbc.update("insert into iam.persons (id, display_name) values (?, 'Approval test reviewer')", loginFixtureId(82));
        jdbc.update("insert into iam.users (id, organization_id, login, display_name, person_id) values (?, ?, '00081', 'Reviewer', ?)",
                approver, organization, loginFixtureId(82));
        jdbc.update("insert into iam.employments (id, person_id, organization_id, employee_no, clearance_level) values (?, ?, ?, '00081', 2)",
                loginFixtureId(83), loginFixtureId(82), organization);
        jdbc.update("insert into iam.assignments (id, employment_id, organization_id, department_id, assignment_type) values (?, ?, ?, ?, 'PRIMARY')",
                loginFixtureId(84), loginFixtureId(83), organization, loginFixtureId(2));
        jdbc.update("insert into iam.role_bindings (assignment_id, role_id) values (?, ?)", loginFixtureId(84), loginFixtureId(51));
        var password = "synthetic-reviewer-password";
        jdbc.update("insert into iam.account_credentials (account_id, credential_type, password_hash) values (?, 'LOCAL_PASSWORD', ?)",
                approver, passwords.encode(password));
        var reviewCsrf = csrf(client, null);
        var signIn = authRequest(client, "POST", "/api/v1/sessions", """
                {"organization_id":"%s","employee_number":"00081","password":"%s"}
                """.formatted(organization, password), reviewCsrf.cookie(), reviewCsrf);
        assertThat(signIn.statusCode()).as(signIn.body()).isEqualTo(200);
        var reviewCookie = cookie(signIn);
        var reviewToken = csrf(client, reviewCookie);

        var draft = keyedRequest(client, "/api/v1/knowledge", """
                {"title":"Independent approval example","body":"Reviewed summary",
                 "source_refs":[{"source_role":"PRIMARY","document_version_id":"%s","source_locator":"p. 1"}]}
                """.formatted(source), cookie, token, "knowledge-approval");
        assertThat(draft.statusCode()).as(draft.body()).isEqualTo(201);
        var payload = JSON.readTree(draft.body());
        var version = UUID.fromString(payload.get("version_id").asString());
        var submitPath = "/api/v1/knowledge/" + payload.get("knowledge_id").asString() + "/versions/" + version + "/submit";
        var submit = authRequest(client, "POST", submitPath, """
                {"reason":"Review source","expected_version":0}
                """, cookie, token);
        assertThat(submit.statusCode()).as(submit.body()).isEqualTo(200);
        var firstStep = JSON.readTree(submit.body()).get("step_id").asString();
        var firstDecisionPath = "/api/v1/approval-steps/" + firstStep + "/decision";
        var decision = """
                {"decision":"APPROVE","expected_version":0}
                """;
        var self = keyedRequest(client, firstDecisionPath, decision, cookie, token, "self-approval");
        assertThat(self.statusCode()).as(self.body()).isEqualTo(403);
        var pending = authRequest(client, "GET", "/api/v1/knowledge/reviews", null, reviewCookie, null);
        assertThat(pending.statusCode()).as(pending.body()).isEqualTo(200);
        assertThat(pending.body()).contains(version.toString()).doesNotContain("Reviewed summary");
        var returned = keyedRequest(client, firstDecisionPath, """
                {"decision":"RETURN","reason":"Confirm the evidence","expected_version":0}
                """, reviewCookie, reviewToken, "return-approval");
        assertThat(returned.statusCode()).as(returned.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select state from knowledge.knowledge_versions where id = ?", String.class, version))
                .isEqualTo("DRAFT");
        var returnedDetail = authRequest(client, "GET", "/api/v1/knowledge/versions/" + version, null, cookie, null);
        assertThat(returnedDetail.statusCode()).as(returnedDetail.body()).isEqualTo(200);
        assertThat(JSON.readTree(returnedDetail.body()).get("approval").get("reason").asString())
                .isEqualTo("Confirm the evidence");
        var resubmit = authRequest(client, "POST", submitPath, """
                {"reason":"Evidence confirmed","expected_version":2}
                """, cookie, token);
        assertThat(resubmit.statusCode()).as(resubmit.body()).isEqualTo(200);
        var step = JSON.readTree(resubmit.body()).get("step_id").asString();
        assertThat(step).isNotEqualTo(firstStep);
        var decisionPath = "/api/v1/approval-steps/" + step + "/decision";
        jdbc.update("""
                update distribution.distribution_targets t set include_descendants = true
                  from distribution.distributions d where d.id = t.distribution_id and d.version_id = ? and d.state = 'PLANNED'
                """, version);
        assertThat(keyedRequest(client, decisionPath, decision, reviewCookie, reviewToken, "changed-targets").statusCode())
                .as("targets changed after submission").isEqualTo(409);
        jdbc.update("""
                update distribution.distribution_targets t set include_descendants = false
                  from distribution.distributions d where d.id = t.distribution_id and d.version_id = ? and d.state = 'PLANNED'
                """, version);
        var approval = keyedRequest(client, decisionPath, decision, reviewCookie, reviewToken, "independent-approval");
        assertThat(approval.statusCode()).as(approval.body()).isEqualTo(202);
        assertThat(keyedRequest(client, decisionPath, decision, reviewCookie, reviewToken, "independent-approval").body())
                .isEqualTo(approval.body());
        assertThat(jdbc.queryForObject("select state from knowledge.knowledge_versions where id = ?", String.class, version))
                .isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("""
                select state from distribution.distributions where version_id = ? and state <> 'CANCELLED'
                """, String.class, version))
                .isEqualTo("QUEUED");
        assertThat(jdbc.queryForObject("select count(*) from distribution.receipts where version_id = ?", Integer.class, version))
                .isZero();
        assertThat(distributionDelivery.deliverNext()).isFalse();
        var inboxPath = "/api/v1/distributions/inbox";
        var waiting = authRequest(client, "GET", inboxPath, null, cookie, null);
        assertThat(waiting.statusCode()).as(waiting.body()).isEqualTo(200);
        assertThat(waiting.body()).doesNotContain(version.toString());

        // Supply a ready index in this isolated database to exercise the delivery worker.
        var index = UUID.randomUUID();
        jdbc.update("""
                insert into knowledge.index_revisions(id, version_id, pipeline_version_id, policy_revision,
                    effective_policy_hash, security_metadata, vector_state, keyword_state)
                select ?, resource_id, ?, policy_revision, effective_policy_hash, '{}', 'READY', 'READY'
                from iam.resource_policies where resource_id = ?
                """, index, loginFixtureId(67), version);
        jdbc.update("update knowledge.knowledge set active_version_id = ?, active_index_revision_id = ? where id = ?",
                version, index, UUID.fromString(payload.get("knowledge_id").asString()));
        assertThat(distributionDelivery.deliverNext()).isTrue();
        assertThat(distributionDelivery.deliverNext()).isFalse();
        var inbox = authRequest(client, "GET", inboxPath, null, reviewCookie, null);
        assertThat(inbox.statusCode()).as(inbox.body()).isEqualTo(200);
        var list = JSON.readTree(inbox.body()).get("items");
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).get("versionId").asString()).isEqualTo(version.toString());
        var receiptPath = "/api/v1/distributions/" + list.get(0).get("id").asString() + "/acknowledgements";
        assertThat(authRequest(client, "POST", receiptPath, null, reviewCookie, reviewToken).statusCode()).isEqualTo(200);

        // Review due: the knowledge stays searchable and the owner department confirms it with a new date.
        assertThat(jdbc.queryForObject("select review_due_at is not null from knowledge.knowledge_versions where id = ?",
                Boolean.class, version)).isTrue();
        jdbc.update("update knowledge.knowledge_versions set review_due_at = now() - interval '1 day' where id = ?", version);
        var due = authRequest(client, "GET", "/api/v1/knowledge/review-due", null, reviewCookie, null);
        assertThat(due.statusCode()).as(due.body()).isEqualTo(200);
        assertThat(due.body()).contains(version.toString());
        var dueVersion = JSON.readTree(due.body()).get(0).get("rowVersion").asLong();
        var reviewed = authRequest(client, "POST", "/api/v1/knowledge/" + payload.get("knowledge_id").asString()
                + "/versions/" + version + "/review-complete", "{\"expected_version\":%d}".formatted(dueVersion),
                reviewCookie, reviewToken);
        assertThat(reviewed.statusCode()).as(reviewed.body()).isEqualTo(200);
        assertThat(authRequest(client, "GET", "/api/v1/knowledge/review-due", null, reviewCookie, null).body())
                .doesNotContain(version.toString());

        exerciseImprovementRevision(client, cookie, token, reviewCookie, reviewToken,
                UUID.fromString(payload.get("knowledge_id").asString()), version);

        // A withdrawn or replaced source marks the knowledge for review instead of hiding it from its readers.
        var document = jdbc.queryForObject("select document_id from intake.document_versions where id = ?", UUID.class, source);
        var activeIndex = jdbc.queryForObject("select active_index_revision_id from intake.documents where id = ?",
                UUID.class, document);
        jdbc.update("update intake.documents set published_version_id = null, active_index_revision_id = null where id = ?",
                document);
        try {
            var stale = authRequest(client, "GET", "/api/v1/knowledge/versions/" + version, null, reviewCookie, null);
            assertThat(stale.statusCode()).as(stale.body()).isEqualTo(200);
            assertThat(JSON.readTree(stale.body()).get("sources").get(0).get("current").asBoolean()).isFalse();
            assertThat(authRequest(client, "GET", inboxPath, null, reviewCookie, null).body()).contains(version.toString());
        } finally {
            jdbc.update("update intake.documents set published_version_id = ?, active_index_revision_id = ? where id = ?",
                    source, activeIndex, document);
        }
    }

    /** Repeated "needs improvement" feedback raises a candidate that opens a revision draft (IMPROVEMENT_FEEDBACK). */
    private void exerciseImprovementRevision(HttpClient client, String cookie, Csrf token, String reviewCookie,
                                             Csrf reviewToken, UUID knowledgeId, UUID version) throws Exception {
        var feedback = authRequest(client, "POST", "/api/v1/feedback", """
                {"target":"KNOWLEDGE","knowledge_version_id":"%s","rating":"NEEDS_IMPROVEMENT","reason_code":"OUTDATED"}
                """.formatted(version), reviewCookie, reviewToken);
        assertThat(feedback.statusCode()).as(feedback.body()).isEqualTo(201);
        jdbc.update("""
                insert into ops.feedback (knowledge_version_id, author_id, rating, reason_code)
                select id, created_by, 'NEEDS_IMPROVEMENT', 'MISSING_INFO' from knowledge.knowledge_versions where id = ?
                """, version);
        assertThat(followUps.detect()).isPositive();
        var listed = authRequest(client, "GET", "/api/v1/knowledge-candidates", null, cookie, null);
        assertThat(listed.statusCode()).as(listed.body()).isEqualTo(200);
        var candidate = java.util.stream.StreamSupport.stream(JSON.readTree(listed.body()).spliterator(), false)
                .filter(item -> "IMPROVEMENT_FEEDBACK".equals(item.get("signal").asString())).findFirst().orElseThrow();
        var knowledge = candidate.get("knowledge");
        assertThat(knowledge.get("versionId").asString()).isEqualTo(version.toString());
        assertThat(knowledge.get("feedbackCount").asInt()).isEqualTo(2);
        assertThat(knowledge.get("reasons").toString()).contains("OUTDATED", "MISSING_INFO");
        assertThat(candidate.get("canPromote").asBoolean()).isTrue();
        var promoted = authRequest(client, "POST", "/api/v1/knowledge-candidates/" + candidate.get("id").asString()
                + "/promote", "{\"expected_version\":%d}".formatted(candidate.get("rowVersion").asLong()), cookie, token);
        assertThat(promoted.statusCode()).as(promoted.body()).isEqualTo(200);
        var revision = UUID.fromString(JSON.readTree(promoted.body()).get("version_id").asString());
        assertThat(revision).isNotEqualTo(version);
        assertThat(jdbc.queryForObject("""
                select state = 'DRAFT' and version_no = 2 and revised_from_id = ? from knowledge.knowledge_versions where id = ?
                """, Boolean.class, version, revision)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from knowledge.knowledge_sources where version_id = ?",
                Integer.class, revision)).isEqualTo(jdbc.queryForObject(
                "select count(*) from knowledge.knowledge_sources where version_id = ?", Integer.class, version));
        assertThat(jdbc.queryForObject("select active_version_id from knowledge.knowledge where id = ?", UUID.class,
                knowledgeId)).as("the published version stays active until the revision is published").isEqualTo(version);
        var again = authRequest(client, "POST", "/api/v1/knowledge/" + knowledgeId + "/versions/" + version + "/revise",
                null, cookie, token);
        assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
        assertThat(JSON.readTree(again.body()).get("version_id").asString()).isEqualTo(revision.toString());
        var draft = authRequest(client, "GET", "/api/v1/knowledge/versions/" + revision, null, cookie, null);
        assertThat(draft.statusCode()).as(draft.body()).isEqualTo(200);
        assertThat(JSON.readTree(draft.body()).get("canEdit").asBoolean()).isTrue();
        // Close the revision so later checks still see a single published version.
        jdbc.update("update casework.knowledge_candidates set status = 'DISMISSED', dismissed_reason = 'test' where status = 'OPEN'");
        jdbc.update("update knowledge.knowledge_versions set state = 'RETIRED', retired_reason = 'RETIRED', retire_note = 'test', published_at = now() where id = ?",
                revision);
    }

    private Csrf csrf(HttpClient client, String sessionCookie) throws Exception {
        var response = authRequest(client, "GET", "/api/v1/authentication/csrf", null, sessionCookie, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        var token = JSON.readTree(response.body());
        return new Csrf(sessionCookie == null ? cookie(response) : sessionCookie,
                token.get("headerName").asString(), token.get("token").asString());
    }

    private HttpResponse<String> authRequest(HttpClient client, String method, String path, String json,
                                             String sessionCookie, Csrf csrf) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (sessionCookie != null) {
            builder.header("Cookie", sessionCookie);
        }
        if (csrf != null) {
            builder.header(csrf.header(), csrf.value());
        }
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        var body = json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json);
        return client.send(builder.method(method, body).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String cookie(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").getLast().split(";", 2)[0];
    }

    private static UUID loginFixtureId(int suffix) {
        return UUID.fromString("82000000-0000-0000-0000-%012d".formatted(suffix));
    }

    private record Csrf(String cookie, String header, String value) {
    }

    private static final class ServiceLogCapture extends AbstractAppender implements AutoCloseable {
        private final Logger serviceLog = (Logger) LogManager.getLogger("com.ekl.framework.logging.service");
        private final List<String> messages = new CopyOnWriteArrayList<>();

        ServiceLogCapture() {
            super("ServiceLogCapture", null, null, true, Property.EMPTY_ARRAY);
            start();
            serviceLog.addAppender(this);
        }

        @Override
        public void append(LogEvent event) {
            messages.add(event.getMessage().getFormattedMessage());
        }

        @Override
        public void close() {
            serviceLog.removeAppender(this);
            stop();
        }
    }

    private static ResourceReadScope readScope(int resourceSuffix) {
        return new ResourceReadScope(fixtureId(1), fixtureId(resourceSuffix), fixtureId(4), 1);
    }

    private static UUID fixtureId(int suffix) {
        return UUID.fromString("81000000-0000-0000-0000-%012d".formatted(suffix));
    }

    private HttpRequest request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DummyGenerationConfiguration {
        @Bean
        GenerationPort dummyGeneration() {
            return (question, context, sources, tokenBudget, promptVersion) -> new GenerationPort.GeneratedAnswer(
                    "Dummy response", sources.keySet().stream().limit(1).toList(),
                    new GenerationPort.Usage(0, 0), "DUMMY", List.of(), "security-test");
        }
    }

    static class TransactionProbeService {
        private final JdbcTemplate jdbc;

        TransactionProbeService(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Transactional(readOnly = true)
        public String databaseReadOnlyMode() {
            return jdbc.queryForObject("show transaction_read_only", String.class);
        }

        @Transactional
        public void writeThenFail() throws ProbeFailure {
            jdbc.update("""
                    insert into ops.scheduled_locks (name, lock_until, locked_at, locked_by)
                    values ('transaction-probe', now(), now(), 'test')
                    """);
            throw new ProbeFailure();
        }
    }

    static class ProbeFailure extends Exception {
    }
}
