// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
// [S103] 2027-01-01 조회 위임 Service를 지워 시험은 BLO 인터페이스로 읽음(BLO는 트랜잭션 프록시가 아님)
package com.ekl.core.it;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.core.it.TestBeans.ProbeFailure;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.utility.MountableFile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 플랫폼 규칙: 마이그레이션과 DB 역할, SQL 점검 스크립트, 모든 API의 접근 규칙 선언, 기본 차단, 서비스 계층 트랜잭션. */
class PlatformRulesTest extends IntegrationTestBase {
    @Test
    void migrationsProvisionTheSchemaAndTheAppUsesItsOwnRole() throws Exception {
        var history = DATABASE.execInContainer("psql", "-U", "postgres", "-d", "ekl", "-Atc",
                "select version from public.flyway_schema_history where success order by installed_rank");
        assertThat(history.getExitCode()).as(history.getStderr()).isZero();
        // [S064] The public test schema is the same result applied as one script (V35), then V36 (S066, sessions out of the DB)
        // and V37 (S071, triage prompt gate), V38 (S072, department duty), V39 (S073, AI draft original).
        var expected = Boolean.parseBoolean(System.getProperty("ekl.privateMigrations", "true"))
                ? java.util.stream.IntStream.rangeClosed(1, 44).mapToObj(Integer::toString).toList() : List.of("35", "36", "37", "38", "39", "40", "41", "42", "43", "44");
        assertThat(history.getStdout().lines().toList()).containsExactlyElementsOf(expected);
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("ekl_app");
        assertThat(jdbc.queryForObject("select has_schema_privilege(current_user, 'iam', 'CREATE')",
                Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from pg_extension where extname = 'vector'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void restoredSqlSmokeTestsPass() throws Exception {
        // [S064] The smoke scripts live with the private migrations (db/); the public test schema has neither.
        org.junit.jupiter.api.Assumptions.assumeTrue(Boolean.parseBoolean(System.getProperty("ekl.privateMigrations", "true"))
                && Files.isDirectory(ROOT.resolve("db")), "private db/ smoke scripts are not present");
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
    void periodicJobsAreNamedForAnExternalScheduler(@org.springframework.beans.factory.annotation.Autowired com.ekl.framework.batch.BatchJobs batchJobs) {
        // [S067] Airflow calls these by name; Core's own triggers are switched off in this test context.
        assertThat(batchJobs.names()).contains("no-reader-check", "policy-graph-check", "knowledge-candidates");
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
    void readsDocumentsAndFoldersThroughTheirBloInterfaces() {
        var organizationId = fixtureId(1);
        var departmentId = fixtureId(2);
        var aclId = fixtureId(4);
        var folderId = fixtureId(5);
        var documentId = fixtureId(6);
        var documentScope = new ResourceReadScope(organizationId, documentId, aclId, 1);
        var folderScope = new ResourceReadScope(organizationId, folderId, aclId, 1);

        assertThat(documents).isInstanceOf(com.ekl.common.document.blo.DocumentBlo.class);
        assertThat(folders).isInstanceOf(com.ekl.common.folder.blo.FolderBlo.class);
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
    void queriesCommonAndEklPackagesThroughTheirBloInterfaces() {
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
}
