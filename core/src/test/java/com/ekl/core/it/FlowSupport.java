// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.common.acl.service.AclService;
import com.ekl.common.auth.service.AuthService;
import com.ekl.common.document.service.DocumentService;
import com.ekl.common.folder.service.FolderService;
import com.ekl.common.group.service.GroupService;
import com.ekl.common.support.service.IdempotencyService;
import com.ekl.common.user.service.UserService;
import com.ekl.common.audit.service.AuditService;
import com.ekl.core.distribution.service.DistributionDeliveryService;
import com.ekl.core.distribution.service.DistributionService;
import com.ekl.core.issue.service.IssueService;
import com.ekl.core.it.TestBeans.TransactionProbeService;
import com.ekl.core.job.service.DocumentIndexService;
import com.ekl.core.job.service.DocumentParseJobService;
import com.ekl.core.job.service.JobService;
import com.ekl.core.knowledge.service.KnowledgeService;
import com.ekl.core.retrieval.service.RetrievalService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared state and HTTP helpers for the Core integration tests: the single test database, the beans the
 * scenarios use, and sign-in, CSRF and request helpers. Test classes get the beans injected; step classes copy
 * them from the running test.
 */
abstract class FlowSupport {
    protected static final JsonMapper JSON = JsonMapper.builder().build();

    protected static final Path ROOT = Path.of("..").toAbsolutePath().normalize();

    protected static final String SMOKE_DATABASE = "ekl_sql_smoke";

    protected static final GenericContainer<?> DATABASE = new GenericContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.1-pg16"))
            .withExposedPorts(5432)
            .withEnv("POSTGRES_DB", "ekl")
            .withEnv("POSTGRES_PASSWORD", "test-admin")
            .withEnv("EKL_DB_OWNER_PASSWORD", "test-owner")
            .withEnv("EKL_DB_APP_PASSWORD", "test-app")
            .withCopyFileToContainer(MountableFile.forHostPath(ROOT.resolve("infra/db/init-ekl.sh")),
                    "/docker-entrypoint-initdb.d/10-ekl.sh");

    static {
        // One database for every test class, so the cached Spring context keeps pointing at it.
        DATABASE.start();
    }

    protected static final Path blobRoot = createBlobRoot();

    private static Path createBlobRoot() {
        try {
            return Files.createTempDirectory("ekl-blobs");
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected TransactionProbeService transactionProbe;

    @Autowired
    protected DocumentService documents;

    @Autowired
    protected FolderService folders;

    @Autowired
    protected AclService policies;

    @Autowired
    protected AuthService auth;

    @Autowired
    protected GroupService groups;

    @Autowired
    protected IdempotencyService idempotency;

    @Autowired
    protected UserService users;

    @Autowired
    protected AuditService audit;

    @Autowired
    protected IssueService cases;

    @Autowired
    protected DistributionService distributions;

    @Autowired
    protected DistributionDeliveryService distributionDelivery;

    @Autowired
    protected JobService jobs;

    @Autowired
    protected DocumentParseJobService parseJobs;

    @Autowired
    protected DocumentIndexService indexJobs;

    @Autowired
    protected com.ekl.core.job.service.GraphExtractionService graphJobs;

    @Autowired
    protected com.ekl.core.document.service.DocumentCategoryService categories;

    @Autowired
    protected KnowledgeService knowledge;

    @Autowired
    protected RetrievalService retrieval;

    @Autowired
    protected com.ekl.core.issue.service.IssueIntakeJobService voiceJobs;

    @Autowired
    protected com.ekl.core.ai.ScriptedTriage triageModel;

    @Autowired
    protected com.ekl.core.ai.ScriptedKnowledgeDraft draftModel;

    @Autowired
    protected com.ekl.core.ai.ScriptedAssistant assistantModel;

    @Autowired
    protected com.ekl.core.knowledge.service.IssueKnowledgeService caseDrafts;

    @Autowired
    protected com.ekl.core.knowledge.service.KnowledgeFollowUpService followUps;

    @Autowired
    protected com.ekl.common.acl.service.NoReaderService noReaders;

    @Autowired
    protected PasswordEncoder passwords;

    @LocalServerPort
    protected int port;

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    protected org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping handlerMapping;

    @Autowired
    protected com.ekl.common.acl.service.AuthorizationService authorization;

    @Autowired
    protected com.ekl.core.retrieval.dao.DocumentQueryDao documentQueries;

    /** Step classes are not Spring beans: they borrow the running test's beans. */
    protected void copyFrom(FlowSupport other) {
        jdbc = other.jdbc;
        transactionProbe = other.transactionProbe;
        documents = other.documents;
        folders = other.folders;
        policies = other.policies;
        auth = other.auth;
        groups = other.groups;
        idempotency = other.idempotency;
        users = other.users;
        audit = other.audit;
        cases = other.cases;
        distributions = other.distributions;
        distributionDelivery = other.distributionDelivery;
        jobs = other.jobs;
        parseJobs = other.parseJobs;
        indexJobs = other.indexJobs;
        graphJobs = other.graphJobs;
        categories = other.categories;
        knowledge = other.knowledge;
        retrieval = other.retrieval;
        voiceJobs = other.voiceJobs;
        triageModel = other.triageModel;
        draftModel = other.draftModel;
        assistantModel = other.assistantModel;
        caseDrafts = other.caseDrafts;
        followUps = other.followUps;
        noReaders = other.noReaders;
        passwords = other.passwords;
        port = other.port;
        handlerMapping = other.handlerMapping;
        authorization = other.authorization;
        documentQueries = other.documentQueries;
    }

    protected static String jdbcUrl(String database) {
        return "jdbc:postgresql://%s:%d/%s".formatted(DATABASE.getHost(), DATABASE.getMappedPort(5432), database);
    }

    protected static void psql(String sql) throws Exception {
        var result = DATABASE.execInContainer("psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "ekl",
                "-c", sql);
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
    }

    protected Csrf csrf(HttpClient client, String sessionCookie) throws Exception {
        var response = authRequest(client, "GET", "/api/v1/authentication/csrf", null, sessionCookie, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        var token = JSON.readTree(response.body());
        return new Csrf(sessionCookie == null ? cookie(response) : sessionCookie,
                token.get("headerName").asString(), token.get("token").asString());
    }

    protected HttpResponse<String> authRequest(HttpClient client, String method, String path, String json,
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

    protected static String cookie(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").getLast().split(";", 2)[0];
    }

    protected static UUID loginFixtureId(int suffix) {
        return UUID.fromString("82000000-0000-0000-0000-%012d".formatted(suffix));
    }

    protected record Csrf(String cookie, String header, String value) {
    }

    protected static ResourceReadScope readScope(int resourceSuffix) {
        return new ResourceReadScope(fixtureId(1), fixtureId(resourceSuffix), fixtureId(4), 1);
    }

    protected static UUID fixtureId(int suffix) {
        return UUID.fromString("81000000-0000-0000-0000-%012d".formatted(suffix));
    }

    protected HttpRequest request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
    }

    protected String signInTestUser(HttpClient client, String employee, String password) throws Exception {
        var preLogin = csrf(client, null);
        var login = authRequest(client, "POST", "/api/v1/sessions", """
                {"organization_id":"%s","employee_number":"%s","password":"%s"}
                """.formatted(loginFixtureId(1), employee, password), preLogin.cookie(), preLogin);
        assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
        return cookie(login);
    }

    protected HttpResponse<String> uploadTextDocument(HttpClient client, String cookie, Csrf token, UUID folder,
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

    protected HttpResponse<String> uploadTextVersion(HttpClient client, String cookie, Csrf token, String path,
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

    protected HttpResponse<String> uploadMultipart(HttpClient client, String cookie, Csrf token, String path,
                                                 String key, String boundary, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary).header("Cookie", cookie)
                .header(token.header(), token.value()).header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> keyedRequest(HttpClient client, String path, String body, String cookie, Csrf token,
                                               String key) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").header("Cookie", cookie)
                .header(token.header(), token.value()).header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    // [S072] PUT with an idempotency key
    protected HttpResponse<String> keyedPut(HttpClient client, String path, String body, String cookie, Csrf token,
                                           String key) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").header("Cookie", cookie)
                .header(token.header(), token.value()).header("Idempotency-Key", key)
                .PUT(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
