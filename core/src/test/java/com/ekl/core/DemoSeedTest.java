// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** The development demo organization and the "sample VOC 3건" action (design 1.9.1, 8.5.1). */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "ekl.demo.enabled=true", "ekl.demo.password=demo-test-password", "ekl.distribution.enabled=false",
        "ekl.voice.worker-enabled=false", "ekl.knowledge-draft.enabled=false" })
class DemoSeedTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final String ORGANIZATION = "90000000-0000-0000-0000-000000000001";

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
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://%s:%d/ekl".formatted(DATABASE.getHost(),
                DATABASE.getMappedPort(5432)));
        registry.add("spring.datasource.username", () -> "ekl_app");
        registry.add("spring.datasource.password", () -> "test-app");
        registry.add("spring.flyway.user", () -> "ekl_owner");
        registry.add("spring.flyway.password", () -> "test-owner");
        registry.add("ekl.blob-root", () -> blobRoot.toString());
        com.ekl.core.it.TestRedis.register(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @LocalServerPort
    private int port;

    @Test
    void demoOrganizationSignsInAndCreatesSyntheticSampleVoices() throws Exception {
        assertThat(jdbc.queryForObject("select count(*) from iam.departments where organization_id = ?::uuid",
                Integer.class, ORGANIZATION)).isEqualTo(4);
        var client = HttpClient.newHttpClient();
        var pre = csrf(client, null);
        var login = send(client, "POST", "/api/v1/sessions", """
                {"organization_id":"%s","employee_number":"00101","password":"demo-test-password"}
                """.formatted(ORGANIZATION), pre[0], pre, null);
        assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
        assertThat(JSON.readTree(login.body()).get("assignmentId").isNull()).isFalse();
        var cookie = login.headers().allValues("Set-Cookie").getLast().split(";", 2)[0];
        var token = csrf(client, cookie);

        var created = send(client, "POST", "/api/v1/demo/sample-issues", null, cookie, token, "demo-1");
        assertThat(created.statusCode()).as(created.body()).isEqualTo(202);
        assertThat(JSON.readTree(created.body()).get("issue_ids").size()).isEqualTo(3);
        assertThat(send(client, "POST", "/api/v1/demo/sample-issues", null, cookie, token, "demo-1").body())
                .isEqualTo(created.body());
        assertThat(send(client, "POST", "/api/v1/demo/sample-issues", null, cookie, token, "demo-2").statusCode())
                .isEqualTo(409);
        assertThat(jdbc.queryForObject("""
                select count(*) from casework.issues v join intake.source_datasets d on d.id = v.dataset_id
                 where v.organization_id = ?::uuid and d.source_type = 'SYNTHETIC'
                """, Integer.class, ORGANIZATION)).isEqualTo(3);
        var list = send(client, "GET", "/api/v1/issues", null, cookie, null, null);
        assertThat(list.statusCode()).as(list.body()).isEqualTo(200);
        var items = JSON.readTree(list.body()).get("items");
        assertThat(items.size()).isEqualTo(3);
        assertThat(items.get(0).get("synthetic").asBoolean()).isTrue();

        // The sales department has no rule on customer support VOCs and sees nothing, not even a count.
        var salesPre = csrf(client, null);
        var sales = send(client, "POST", "/api/v1/sessions", """
                {"organization_id":"%s","employee_number":"00105","password":"demo-test-password"}
                """.formatted(ORGANIZATION), salesPre[0], salesPre, null);
        assertThat(sales.statusCode()).as(sales.body()).isEqualTo(200);
        var salesCookie = sales.headers().allValues("Set-Cookie").getLast().split(";", 2)[0];
        assertThat(JSON.readTree(send(client, "GET", "/api/v1/issues", null, salesCookie, null, null).body())
                .get("items").size()).isZero();
        assertThat(UUID.fromString(JSON.readTree(created.body()).get("issue_ids").get(0).asString())).isNotNull();
    }

    private String[] csrf(HttpClient client, String cookie) throws Exception {
        var response = send(client, "GET", "/api/v1/authentication/csrf", null, cookie, null, null);
        var token = JSON.readTree(response.body());
        var session = cookie != null ? cookie : response.headers().allValues("Set-Cookie").getLast().split(";", 2)[0];
        return new String[] {session, token.get("headerName").asString(), token.get("token").asString()};
    }

    private HttpResponse<String> send(HttpClient client, String method, String path, String json, String cookie,
                                      String[] csrf, String key) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (cookie != null) builder.header("Cookie", cookie);
        if (csrf != null) builder.header(csrf[1], csrf[2]);
        if (key != null) builder.header("Idempotency-Key", key);
        if (json != null) builder.header("Content-Type", "application/json");
        var body = json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json);
        return client.send(builder.method(method, body).build(), HttpResponse.BodyHandlers.ofString());
    }
}
