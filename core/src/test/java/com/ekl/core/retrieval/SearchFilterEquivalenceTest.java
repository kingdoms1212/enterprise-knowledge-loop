// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S103] 2027-01-01 시험에서만 쓰던 Service(조회 위임 15개)를 지우고 시험은 BLO 인터페이스로 확인
package com.ekl.core.retrieval;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.acl.service.PolicyGraphCheckService;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.ReadFilter;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The search filter (Core computes ACL id sets, SQL compares columns) allows exactly the resources the per-resource
 * evaluation allows for READ and SEARCH (AuthorizationService.searchableScopes over every resource). Fixed cases name
 * each rule once; generated organizations mix them. A size comparison of the two ways is printed with "PERF|".
 */
@Testcontainers
@SpringBootTest(properties = { "ekl.distribution.enabled=false", "ekl.voice.worker-enabled=false",
        "ekl.knowledge-draft.enabled=false", "ekl.knowledge-candidates.enabled=false", "ekl.no-reader.enabled=false", "ekl.policy-graph-check.enabled=false" })
class SearchFilterEquivalenceTest {
    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final List<String> TYPES = List.of("DOCUMENT", "KNOWLEDGE_VERSION", "ISSUE", "FOLDER");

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

    @Autowired
    private AuthorizationBlo authorization;

    @Autowired
    private DocumentQueryDao queries;

    @Autowired
    private AuthorizationBlo authorizationBlo;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private PolicyGraphDao graph;

    @Autowired
    private PolicyGraphCheckService graphCheck;

    /** One resource per rule, with the expected answer for the person it is written for. */
    @Test
    void fixedCasesMatchPerResourceEvaluation() {
        var w = new World(1);
        var ops = w.department("Operations");
        var support = w.department("Support");
        var customer = w.customer("C1");
        var otherCustomer = w.customer("C2");
        var person = w.person("10001", 2);
        var opsSeat = w.assignment(person, ops, "PRIMARY", w.readSearch);
        var supportSeat = w.assignment(person, support, "CONCURRENT", w.readSearch);
        w.scopeGrant(opsSeat, "CUSTOMER", customer);
        var readOnly = w.assignment(w.person("10002", 3), ops, "PRIMARY", w.readOnly);

        var open = w.acl(w.ace(w.everyone, "READ", "ALLOW"), w.ace(w.everyone, "SEARCH", "ALLOW"));
        var personDenied = w.acl(w.ace(w.everyone, "READ", "ALLOW"), w.ace(w.everyone, "SEARCH", "ALLOW"),
                w.ace(person.principal(), "READ", "DENY"));
        var opsSearchDenied = w.acl(w.ace(w.everyone, "READ", "ALLOW"), w.ace(w.everyone, "SEARCH", "ALLOW"),
                w.ace(w.departmentPrincipal(ops), "SEARCH", "DENY"));
        var readOnlyAcl = w.acl(w.ace(w.everyone, "READ", "ALLOW"));
        var expired = w.acl(w.expiredAce(w.everyone, "READ"), w.ace(w.everyone, "SEARCH", "ALLOW"));
        var supportOnly = w.acl(w.ace(w.departmentPrincipal(support), "READ", "ALLOW"),
                w.ace(w.departmentPrincipal(support), "SEARCH", "ALLOW"));
        var emergencyOnly = w.acl(w.ace(w.everyone, "SEARCH", "ALLOW"));

        var deniedFolder = w.resource("FOLDER", personDenied, null, 1);
        var openFolder = w.resource("FOLDER", open, null, 1);
        var cases = new HashMap<String, UUID>();
        cases.put("open", w.resource("DOCUMENT", open, openFolder, 1));
        // The child broke inheritance with its own allowing ACL; the DENY on the parent path still applies.
        cases.put("inheritance broken under DENY", w.resource("DOCUMENT", open, deniedFolder, 1));
        cases.put("DENY option on SEARCH", w.resource("DOCUMENT", opsSearchDenied, null, 1));
        cases.put("READ without SEARCH", w.resource("DOCUMENT", readOnlyAcl, null, 1));
        cases.put("clearance short", w.resource("DOCUMENT", open, null, 3));
        cases.put("classification missing", w.resource("DOCUMENT", open, null, null));
        var restricted = w.resource("DOCUMENT", open, null, 1, "CUSTOMER");
        w.scopeValue(restricted, "CUSTOMER", customer);
        cases.put("RESTRICTED in scope", restricted);
        var outOfScope = w.resource("DOCUMENT", open, null, 1, "CUSTOMER");
        w.scopeValue(outOfScope, "CUSTOMER", otherCustomer);
        cases.put("RESTRICTED out of scope", outOfScope);
        var hiddenSource = w.resource("DOCUMENT", supportOnly, null, 1);
        var middle = w.resource("KNOWLEDGE_VERSION", open, null, 1);
        w.dependency(middle, hiddenSource, "READ");
        var top = w.resource("KNOWLEDGE_VERSION", open, null, 1);
        w.dependency(top, middle, "READ");
        cases.put("source two levels down hidden", top);
        var shownMiddle = w.resource("KNOWLEDGE_VERSION", open, null, 1);
        w.dependency(shownMiddle, cases.get("open"), "READ");
        var shownTop = w.resource("KNOWLEDGE_VERSION", open, null, 1);
        w.dependency(shownTop, shownMiddle, "READ");
        cases.put("source two levels down readable", shownTop);
        var emergency = w.resource("DOCUMENT", emergencyOnly, null, 1);
        w.emergencyAce(emergencyOnly, emergency, person);
        cases.put("emergency READ only", emergency);
        cases.put("expired ACE", w.resource("DOCUMENT", expired, null, 1));
        cases.put("support department only", w.resource("DOCUMENT", supportOnly, null, 1));
        var blocked = w.resource("DOCUMENT", open, null, 1);
        jdbc.update("update iam.resource_policies set blocked = true, blocked_reason = 'test' where resource_id = ?", blocked);
        cases.put("blocked", blocked);
        var archived = w.resource("FOLDER", open, null, 1);
        w.archive(archived);
        cases.put("parent archived", w.resource("DOCUMENT", open, archived, 1));
        w.refresh();

        var opsSession = w.session(opsSeat);
        var opsAllowed = Set.of("open", "RESTRICTED in scope", "source two levels down readable");
        cases.forEach((name, id) -> assertThat(searchable(opsSession, id)).as(name).isEqualTo(opsAllowed.contains(name)));
        // Switching to the support assignment of the same person changes the department and the scope grants.
        var supportSession = w.session(supportSeat);
        var supportAllowed = Set.of("open", "DENY option on SEARCH", "support department only",
                "source two levels down readable", "source two levels down hidden");
        cases.forEach((name, id) -> assertThat(searchable(supportSession, id)).as("support: " + name)
                .isEqualTo(supportAllowed.contains(name)));
        assertThat(authorization.searchFilter(w.session(readOnly)).isEmpty()).isTrue();
        w.sessions().forEach(this::assertEquivalent);
    }

    /** Generated organizations: trees, ACE mixes, scopes, sources, cycles and missing parents. */
    @Test
    void generatedOrganizationsMatchPerResourceEvaluation() {
        int allowed = 0;
        int compared = 0;
        for (int seed = 1; seed <= 6; seed++) {
            var w = generated(seed, 160, 24);
            for (var session : w.sessions()) {
                var counts = assertEquivalent(session);
                allowed += counts[0];
                compared += counts[1];
            }
        }
        System.out.printf("EQUIV|generated organizations=6 comparisons=%d allowed=%d%n", compared, allowed);
        assertThat(allowed).isPositive();
        assertThat(allowed).isLessThan(compared);
    }

    /**
     * The daily check finds no drift right after Core's own refresh (cycles and deep chains included), and rewrites
     * the rows of a resource whose rows were lost, changed or added outside Core.
     */
    @Test
    void lookupTablesMatchTheLedgerAndDriftIsRepaired() {
        generated(7, 160, 24);
        assertThat(graph.driftedPaths(1000)).isEmpty();
        assertThat(graph.driftedDependencies(1000)).isEmpty();

        var lost = jdbc.queryForObject("select resource_id from iam.resource_policy_paths limit 1", UUID.class);
        jdbc.update("delete from iam.resource_policy_paths where resource_id = ?", lost);
        var stale = jdbc.queryForObject("""
                select resource_id from iam.resource_policy_paths where ancestor_acl_id is not null and resource_id <> ? limit 1
                """, UUID.class, lost);
        jdbc.update("update iam.resource_policy_paths set ancestor_acl_id = gen_random_uuid() where resource_id = ?", stale);
        var extra = jdbc.queryForObject("select resource_id from iam.resource_dependency_closure limit 1", UUID.class);
        jdbc.update("insert into iam.resource_dependency_closure (resource_id, source_resource_id, action) values (?, gen_random_uuid(), 'READ')",
                extra);

        assertThat(graph.driftedPaths(1000)).contains(lost, stale);
        assertThat(graph.driftedDependencies(1000)).contains(extra);
        var repaired = graphCheck.checkAndRepair();
        assertThat(repaired.paths()).isGreaterThanOrEqualTo(2);
        assertThat(repaired.dependencies()).isPositive();
        assertThat(graph.driftedPaths(1000)).isEmpty();
        assertThat(graph.driftedDependencies(1000)).isEmpty();
    }

    /**
     * Permission work per search request: the per-resource way (evaluate every resource in Java, pass one row per
     * allowed resource) against the filter way (fold the subject's ACEs, compare columns in SQL). Ranking is left out.
     */
    @Test
    void comparesTheCostOfBothWays() {
        var sizes = System.getenv().getOrDefault("EKL_PERF_SIZES", "10000");
        var aclCounts = System.getenv().getOrDefault("EKL_PERF_ACLS", "100,1000");
        for (var size : sizes.split(",")) {
            for (var acls : aclCounts.split(",")) {
                var w = generated(1000 + Integer.parseInt(acls.strip()), Integer.parseInt(size.strip()),
                        Integer.parseInt(acls.strip()));
                var session = w.sessions().getFirst();
                var ids = jdbc.queryForList("""
                        select p.resource_id from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                         where p.organization_id = ? and r.resource_type = 'DOCUMENT'
                        """, UUID.class, w.org);
                long oldJava = Long.MAX_VALUE, oldSql = Long.MAX_VALUE, newJava = Long.MAX_VALUE, newSql = Long.MAX_VALUE;
                int oldParam = 0, newParam = 0, oldCount = 0, newCount = 0;
                for (int run = 0; run < 5; run++) {
                    long started = System.nanoTime();
                    var scopes = authorization.searchableScopes(session, ids, "DOCUMENT");
                    oldJava = Math.min(oldJava, System.nanoTime() - started);
                    var allowedJson = scopes.stream().map(scope -> "{\"resource_id\":\"%s\",\"acl_id\":\"%s\",\"revision\":%d}"
                            .formatted(scope.resourceId(), scope.aclId(), scope.policyRevision()))
                            .collect(Collectors.joining(",", "[", "]"));
                    oldParam = allowedJson.length();
                    started = System.nanoTime();
                    oldCount = jdbc.queryForObject("""
                            select count(*) from jsonb_to_recordset(cast(? as jsonb)) as a(resource_id uuid, acl_id uuid, revision bigint)
                              join iam.resource_policies p on p.resource_id = a.resource_id and p.acl_id = a.acl_id
                               and p.policy_revision = a.revision
                            """, Integer.class, allowedJson);
                    oldSql = Math.min(oldSql, System.nanoTime() - started);

                    started = System.nanoTime();
                    var filter = authorization.searchFilter(session);
                    newJava = Math.min(newJava, System.nanoTime() - started);
                    newParam = parameterSize(filter);
                    started = System.nanoTime();
                    newCount = queries.permitted(filter, "DOCUMENT").size();
                    newSql = Math.min(newSql, System.nanoTime() - started);
                }
                assertThat(newCount).isEqualTo(oldCount);
                if (System.getenv("EKL_PERF_EXPLAIN") != null) explainPermitted(authorization.searchFilter(session));
                System.out.printf("PERF|resources=%d|acls=%d|allowed=%d|old_java_ms=%.1f|old_sql_ms=%.1f|old_param_bytes=%d"
                                + "|new_java_ms=%.1f|new_sql_ms=%.1f|new_param_bytes=%d%n", ids.size(), Integer.parseInt(acls.strip()),
                        newCount, oldJava / 1e6, oldSql / 1e6, oldParam, newJava / 1e6, newSql / 1e6, newParam);
            }
        }
    }

    /** Prints the execution plan of the search filter on the generated data (EKL_PERF_EXPLAIN set). */
    private void explainPermitted(SearchFilter filter) {
        try {
            var dao = Class.forName("com.ekl.core.retrieval.dao.DocumentQueryDaoImpl");
            var permitted = dao.getDeclaredField("PERMITTED");
            permitted.setAccessible(true);
            var bind = dao.getDeclaredMethod("bind", JdbcClient.StatementSpec.class, SearchFilter.class);
            bind.setAccessible(true);
            jdbc.execute("analyze");
            var sql = "explain (analyze, buffers) select p.resource_id from iam.resource_policies p"
                    + " join iam.secured_resources sr on sr.id = p.resource_id and sr.organization_id = p.organization_id"
                    + " where sr.resource_type = :type and " + permitted.get(null);
            var spec = (JdbcClient.StatementSpec) bind.invoke(null, JdbcClient.create(jdbc.getDataSource()).sql(sql), filter);
            spec.param("type", "DOCUMENT").query(String.class).list().forEach(line -> System.out.println("PLAN|" + line));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static int parameterSize(SearchFilter filter) {
        int uuids = filter.searchAclIds().size() + filter.deniedAclIds().size()
                + filter.sourceAclIds().values().stream().mapToInt(Set::size).sum()
                + filter.sourceDeniedAclIds().values().stream().mapToInt(Set::size).sum() + filter.scopes().size();
        return uuids * 37 + 8;
    }

    private boolean searchable(SessionContext session, UUID resource) {
        var type = jdbc.queryForObject("select resource_type from iam.secured_resources where id = ?", String.class, resource);
        boolean single = authorization.searchableScopes(session, List.of(resource), type).size() == 1;
        boolean filtered = queries.permitted(authorization.searchFilter(session), type).contains(resource);
        assertThat(filtered).as("filter and evaluation for %s", resource).isEqualTo(single);
        return single;
    }

    private Set<UUID> listed(ReadFilter filter, String type) {
        var condition = filter.condition("r.id");
        return new HashSet<>(jdbcClient.sql("select r.id from iam.secured_resources r where r.organization_id = :__org"
                        + " and r.resource_type = :__type and " + condition.sql())
                .params(condition.parameters()).param("__org", filter.organizationId()).param("__type", type)
                .query(UUID.class).list());
    }

    /** Returns {allowed, compared}. */
    private int[] assertEquivalent(SessionContext session) {
        var filter = authorization.searchFilter(session);
        int allowed = 0, compared = 0;
        for (var type : TYPES) {
            var ids = jdbc.queryForList("""
                    select p.resource_id from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                     where p.organization_id = ? and r.resource_type = ? order by p.resource_id
                    """, UUID.class, session.organizationId(), type);
            var expected = authorization.searchableScopes(session, ids, type).stream()
                    .map(ResourceSearchScope::resourceId).collect(Collectors.toSet());
            var actual = new HashSet<>(queries.permitted(filter, type));
            assertThat(actual).as("%s for assignment %s", type, session.assignmentId()).isEqualTo(expected);
            // The list filters (READ, and DOCUMENT_MANAGE for the folder manage flag) decide like evaluation too.
            var readable = authorization.readableScopes(session, ids, type).keySet();
            assertThat(listed(authorizationBlo.readFilter(session), type))
                    .as("READ list %s for assignment %s", type, session.assignmentId()).isEqualTo(readable);
            var manageable = ids.stream().filter(id -> {
                var decision = authorizationBlo.check(session, id, type, "DOCUMENT_MANAGE");
                return decision.allowed() && !decision.emergency();
            }).collect(Collectors.toSet());
            assertThat(listed(authorizationBlo.actionFilter(session, "DOCUMENT_MANAGE"), type))
                    .as("DOCUMENT_MANAGE list %s for assignment %s", type, session.assignmentId()).isEqualTo(manageable);
            allowed += expected.size();
            compared += ids.size();
        }
        return new int[] {allowed, compared};
    }

    private World generated(long seed, int documents, int aclCount) {
        var w = new World(seed);
        var random = w.random;
        var departments = new ArrayList<UUID>();
        for (int i = 0; i < 4; i++) departments.add(w.department("D" + i));
        var customers = List.of(w.customer("C1"), w.customer("C2"));
        var groups = List.of(w.group("G1"), w.group("G2"));
        var seats = new ArrayList<UUID>();
        for (int i = 0; i < 6; i++) {
            Integer clearance = i == 5 ? null : random.nextInt(4);
            var person = w.person("2%04d".formatted(i), clearance);
            var seat = w.assignment(person, departments.get(random.nextInt(4)), "PRIMARY",
                    i == 4 ? w.readOnly : w.readSearch);
            seats.add(seat);
            if (i == 0) seats.add(w.assignment(person, departments.get((departments.indexOf(w.departmentOf(seat)) + 1) % 4),
                    "CONCURRENT", w.readSearch));
        }
        for (var seat : seats) {
            if (random.nextInt(3) == 0) w.membership(seat, groups.get(random.nextInt(2)));
            if (random.nextInt(2) == 0) w.scopeGrant(seat, "CUSTOMER", customers.get(random.nextInt(2)));
            if (random.nextInt(3) == 0) w.scopeGrant(seat, "DEPARTMENT", departments.get(random.nextInt(4)));
        }
        var principals = new ArrayList<UUID>(w.principals);
        var acls = new ArrayList<UUID>();
        for (int i = 0; i < aclCount; i++) {
            var aces = new ArrayList<Ace>();
            int count = 1 + random.nextInt(4);
            for (int j = 0; j < count; j++) {
                var principal = j == 0 && random.nextInt(3) > 0 ? w.everyone : principals.get(random.nextInt(principals.size()));
                var action = switch (random.nextInt(5)) { case 0, 1 -> "READ"; case 2, 3 -> "SEARCH"; default -> "COMMENT"; };
                int kind = random.nextInt(20);
                aces.add(kind < 3 ? w.ace(principal, action, "DENY") : kind == 3 ? w.expiredAce(principal, action)
                        : kind == 4 ? w.futureAce(principal, action) : w.ace(principal, action, "ALLOW"));
            }
            if (random.nextInt(2) == 0) {
                aces.add(w.ace(w.everyone, "READ", "ALLOW"));
                aces.add(w.ace(w.everyone, "SEARCH", "ALLOW"));
            }
            acls.add(w.acl(aces.toArray(Ace[]::new)));
        }
        var folders = new ArrayList<UUID>();
        int folderCount = Math.max(6, documents / 20);
        for (int i = 0; i < folderCount; i++) {
            var parent = folders.isEmpty() || random.nextInt(3) == 0 ? null : folders.get(random.nextInt(folders.size()));
            var folder = w.resource("FOLDER", acls.get(random.nextInt(acls.size())), parent, random.nextInt(4));
            if (random.nextInt(25) == 0) w.archive(folder);
            folders.add(folder);
        }
        // A parent cycle written behind Core's back and a parent without a policy row: both deny like evaluation.
        var loopA = w.resource("FOLDER", acls.getFirst(), null, 0);
        var loopB = w.resource("FOLDER", acls.getFirst(), loopA, 0);
        jdbc.update("update iam.resource_policies set parent_resource_id = ? where resource_id = ?", loopB, loopA);
        folders.add(loopB);
        var orphanParent = UUID.randomUUID();
        jdbc.update("insert into iam.secured_resources (id, organization_id, resource_type, owner_id) values (?, ?, 'FOLDER', ?)",
                orphanParent, w.org, w.creator);
        w.resource("DOCUMENT", acls.getFirst(), orphanParent, 0);
        var all = new ArrayList<UUID>();
        var batch = new ArrayList<Object[]>();
        var policies = new ArrayList<Object[]>();
        for (int i = 0; i < documents; i++) {
            var id = UUID.randomUUID();
            var parent = random.nextInt(4) == 0 ? null : folders.get(random.nextInt(folders.size()));
            Integer level = random.nextInt(30) == 0 ? null : random.nextInt(4);
            String customerMode = random.nextInt(6) == 0 ? "RESTRICTED" : "NOT_APPLICABLE";
            String departmentMode = random.nextInt(8) == 0 ? "RESTRICTED" : "NOT_APPLICABLE";
            boolean blocked = random.nextInt(30) == 0;
            batch.add(new Object[] {id, w.org, "DOCUMENT", w.creator});
            policies.add(new Object[] {id, w.org, departments.getFirst(), acls.get(random.nextInt(acls.size())), level,
                    parent, departmentMode, customerMode, blocked, blocked ? "generated" : null});
            all.add(id);
        }
        jdbc.batchUpdate("insert into iam.secured_resources (id, organization_id, resource_type, owner_id) values (?, ?, ?, ?)", batch);
        jdbc.batchUpdate("""
                insert into iam.resource_policies (resource_id, organization_id, owner_department_id, acl_id,
                    classification_level, sharing_scope, parent_resource_id, department_scope_mode, customer_scope_mode,
                    project_scope_mode, effective_policy_hash, blocked, blocked_reason)
                values (?, ?, ?, ?, ?, 'DEPARTMENT', ?, ?, ?, 'NOT_APPLICABLE', sha256('generated'), ?, ?)
                """, policies);
        var scopeRows = new ArrayList<Object[]>();
        for (var row : policies) {
            if ("RESTRICTED".equals(row[7])) scopeRows.add(new Object[] {row[0], "CUSTOMER", null, customers.get(random.nextInt(2))});
            if ("RESTRICTED".equals(row[6])) scopeRows.add(new Object[] {row[0], "DEPARTMENT", departments.get(random.nextInt(4)), null});
        }
        jdbc.batchUpdate("""
                insert into iam.resource_scope_values (resource_id, dimension, department_id, customer_id) values (?, ?, ?, ?)
                """, scopeRows);
        var derived = new ArrayList<UUID>();
        int derivedCount = Math.max(8, documents / 8);
        for (int i = 0; i < derivedCount; i++) {
            var type = random.nextInt(4) == 0 ? "ISSUE" : "KNOWLEDGE_VERSION";
            var id = w.resource(type, acls.get(random.nextInt(acls.size())), null, random.nextInt(4));
            int sources = 1 + random.nextInt(2);
            for (int j = 0; j < sources; j++) {
                var pool = !derived.isEmpty() && random.nextInt(3) == 0 ? derived : all;
                w.dependency(id, pool.get(random.nextInt(pool.size())), random.nextInt(10) == 0 ? "SEARCH" : "READ");
            }
            derived.add(id);
        }
        if (derived.size() > 2) w.dependency(derived.get(0), derived.get(1), "READ");
        if (derived.size() > 2) w.dependency(derived.get(1), derived.get(0), "READ");
        for (int i = 0; i < 3; i++) {
            var seatPerson = w.personOf(seats.get(random.nextInt(seats.size())));
            var acl = acls.get(random.nextInt(acls.size()));
            w.emergencyAce(acl, all.get(random.nextInt(all.size())), seatPerson);
        }
        w.refresh();
        return w;
    }

    private record Person(UUID id, UUID account, UUID employment, String number, UUID principal) {
    }

    private record Ace(UUID principal, String action, String effect, String validFrom, String expiresAt) {
    }

    /** A synthetic organization written straight into the ledger, then indexed like Core does after changes. */
    private final class World {
        final UUID org = UUID.randomUUID();
        final Random random;
        final UUID creator;
        final UUID everyone = UUID.randomUUID();
        final UUID readSearch = UUID.randomUUID();
        final UUID readOnly = UUID.randomUUID();
        final List<UUID> principals = new ArrayList<>();
        final Map<UUID, UUID> departmentPrincipals = new HashMap<>();
        final Map<UUID, UUID> seatDepartments = new HashMap<>();
        final Map<UUID, Person> seatPeople = new HashMap<>();
        final List<UUID> seats = new ArrayList<>();
        final List<UUID> resources = new ArrayList<>();

        World(long seed) {
            random = new Random(seed);
            jdbc.update("insert into iam.organizations (id, name) values (?, ?)", org, "Search filter " + org);
            var home = department("Owner");
            var person = UUID.randomUUID();
            creator = UUID.randomUUID();
            jdbc.update("insert into iam.persons (id, display_name) values (?, 'Creator')", person);
            jdbc.update("insert into iam.users (id, organization_id, login, display_name, person_id) values (?, ?, '09999', 'Creator', ?)",
                    creator, org, person);
            jdbc.update("insert into iam.principals (id, organization_id, kind) values (?, ?, 'EVERYONE')", everyone, org);
            principals.add(everyone);
            role(readSearch, "READ", "SEARCH", "COMMENT");
            role(readOnly, "READ");
            seatDepartments.put(null, home);
        }

        private void role(UUID id, String... permissions) {
            jdbc.update("insert into iam.roles (id, code) values (?, ?)", id, "SF_" + id);
            for (var permission : permissions) {
                jdbc.update("insert into iam.role_permissions (role_id, permission_code) values (?, ?)", id, permission);
            }
            var principal = UUID.randomUUID();
            jdbc.update("insert into iam.principals (id, organization_id, kind, role_id) values (?, ?, 'ROLE', ?)", principal, org, id);
            principals.add(principal);
        }

        UUID department(String name) {
            var id = UUID.randomUUID();
            jdbc.update("insert into iam.departments (id, organization_id, name) values (?, ?, ?)", id, org, name);
            var principal = UUID.randomUUID();
            jdbc.update("insert into iam.principals (id, organization_id, kind, department_id) values (?, ?, 'DEPARTMENT', ?)",
                    principal, org, id);
            departmentPrincipals.put(id, principal);
            principals.add(principal);
            return id;
        }

        UUID departmentPrincipal(UUID department) {
            return departmentPrincipals.get(department);
        }

        UUID departmentOf(UUID seat) {
            return seatDepartments.get(seat);
        }

        Person personOf(UUID seat) {
            return seatPeople.get(seat);
        }

        UUID customer(String code) {
            var id = UUID.randomUUID();
            jdbc.update("insert into iam.secured_resources (id, organization_id, resource_type) values (?, ?, 'CUSTOMER')", id, org);
            jdbc.update("insert into iam.customers (id, organization_id, code, name) values (?, ?, ?, ?)", id, org, code, code);
            return id;
        }

        UUID group(String name) {
            var id = UUID.randomUUID();
            jdbc.update("insert into iam.groups (id, organization_id, name, group_type) values (?, ?, ?, 'TEAM')", id, org, name);
            var principal = UUID.randomUUID();
            jdbc.update("insert into iam.principals (id, organization_id, kind, group_id) values (?, ?, 'GROUP', ?)", principal, org, id);
            principals.add(principal);
            return id;
        }

        Person person(String number, Integer clearance) {
            var id = UUID.randomUUID();
            var account = UUID.randomUUID();
            var employment = UUID.randomUUID();
            var principal = UUID.randomUUID();
            jdbc.update("insert into iam.persons (id, display_name) values (?, ?)", id, "P" + number);
            jdbc.update("insert into iam.users (id, organization_id, login, display_name, person_id) values (?, ?, ?, ?, ?)",
                    account, org, number, "P" + number, id);
            jdbc.update("insert into iam.employments (id, person_id, organization_id, employee_no, clearance_level) values (?, ?, ?, ?, ?)",
                    employment, id, org, number, clearance);
            jdbc.update("insert into iam.principals (id, organization_id, kind, user_id, person_id) values (?, ?, 'USER', ?, ?)",
                    principal, org, account, id);
            principals.add(principal);
            return new Person(id, account, employment, number, principal);
        }

        UUID assignment(Person person, UUID department, String type, UUID role) {
            var id = UUID.randomUUID();
            jdbc.update("""
                    insert into iam.assignments (id, employment_id, organization_id, department_id, assignment_type, valid_from)
                    values (?, ?, ?, ?, ?, now() - interval '1 day')
                    """, id, person.employment(), org, department, type);
            jdbc.update("insert into iam.role_bindings (assignment_id, role_id, valid_from) values (?, ?, now() - interval '1 day')",
                    id, role);
            seatDepartments.put(id, department);
            seatPeople.put(id, person);
            seats.add(id);
            return id;
        }

        void membership(UUID seat, UUID group) {
            jdbc.update("""
                    insert into iam.group_memberships (assignment_id, organization_id, group_id, valid_from)
                    values (?, ?, ?, now() - interval '1 day') on conflict do nothing
                    """, seat, org, group);
        }

        void scopeGrant(UUID seat, String dimension, UUID value) {
            jdbc.update("""
                    insert into iam.assignment_scope_grants (assignment_id, organization_id, dimension, department_id,
                        customer_id, valid_from)
                    values (?, ?, ?, ?, ?, now() - interval '1 day')
                    """, seat, org, dimension, "DEPARTMENT".equals(dimension) ? value : null,
                    "CUSTOMER".equals(dimension) ? value : null);
        }

        Ace ace(UUID principal, String action, String effect) {
            return new Ace(principal, action, effect, "now() - interval '1 day'", "null");
        }

        Ace expiredAce(UUID principal, String action) {
            return new Ace(principal, action, "ALLOW", "now() - interval '2 days'", "now() - interval '1 day'");
        }

        Ace futureAce(UUID principal, String action) {
            return new Ace(principal, action, "ALLOW", "now() + interval '1 day'", "null");
        }

        UUID acl(Ace... aces) {
            var id = UUID.randomUUID();
            jdbc.update("""
                    insert into iam.acls (id, organization_id, canonical_hash, canonical_json, policy_version, created_by)
                    values (?, ?, sha256(convert_to(cast(? as text), 'UTF8')), '{}', 1, ?)
                    """, id, org, id.toString(), creator);
            for (var ace : aces) {
                jdbc.update("""
                        insert into iam.aces (acl_id, principal_id, action, effect, valid_from, expires_at, created_by)
                        values (?, ?, ?, ?, %s, %s, ?) on conflict do nothing
                        """.formatted(ace.validFrom(), ace.expiresAt()), id, ace.principal(), ace.action(), ace.effect(), creator);
            }
            return id;
        }

        /** An approved emergency READ for the person on the resource, added to the resource's ACL like Core does. */
        void emergencyAce(UUID acl, UUID resource, Person person) {
            var grant = UUID.randomUUID();
            jdbc.update("""
                    insert into iam.emergency_access_grants (id, organization_id, resource_id, requester_id, reason, state,
                        decided_by, decided_at, valid_from, expires_at)
                    values (?, ?, ?, ?, 'test', 'APPROVED', ?, now(), now() - interval '1 minute', now() + interval '1 hour')
                    """, grant, org, resource, person.account(), creator);
            jdbc.update("""
                    insert into iam.aces (acl_id, principal_id, action, effect, valid_from, expires_at, created_by, emergency_grant_id)
                    values (?, ?, 'READ', 'ALLOW', now() - interval '1 minute', now() + interval '1 hour', ?, ?)
                    """, acl, person.principal(), creator, grant);
        }

        UUID resource(String type, UUID acl, UUID parent, Integer level, String... restricted) {
            var id = UUID.randomUUID();
            var modes = Set.of(restricted);
            jdbc.update("insert into iam.secured_resources (id, organization_id, resource_type, owner_id) values (?, ?, ?, ?)",
                    id, org, type, creator);
            jdbc.update("""
                    insert into iam.resource_policies (resource_id, organization_id, owner_department_id, acl_id,
                        classification_level, sharing_scope, parent_resource_id, department_scope_mode, customer_scope_mode,
                        project_scope_mode, effective_policy_hash)
                    values (?, ?, ?, ?, ?, 'DEPARTMENT', ?, ?, ?, ?, sha256('fixed'))
                    """, id, org, seatDepartments.get(null), acl, level, parent,
                    modes.contains("DEPARTMENT") ? "RESTRICTED" : "NOT_APPLICABLE",
                    modes.contains("CUSTOMER") ? "RESTRICTED" : "NOT_APPLICABLE", "NOT_APPLICABLE");
            if ("FOLDER".equals(type)) {
                jdbc.update("""
                        insert into intake.document_folders (id, organization_id, owner_department_id, name, created_by)
                        values (?, ?, ?, ?, ?)
                        """, id, org, seatDepartments.get(null), "F" + id, creator);
            }
            resources.add(id);
            return id;
        }

        void archive(UUID folder) {
            jdbc.update("update intake.document_folders set archived_at = now(), archived_by = ? where id = ?", creator, folder);
        }

        void scopeValue(UUID resource, String dimension, UUID value) {
            jdbc.update("insert into iam.resource_scope_values (resource_id, dimension, department_id, customer_id) values (?, ?, ?, ?)",
                    resource, dimension, "DEPARTMENT".equals(dimension) ? value : null, "CUSTOMER".equals(dimension) ? value : null);
        }

        void dependency(UUID resource, UUID source, String action) {
            jdbc.update("""
                    insert into iam.resource_dependencies (resource_id, depends_on_resource_id, required_action)
                    values (?, ?, ?) on conflict do nothing
                    """, resource, source, action);
        }

        /** What Core does after a change, for every resource of the organization at once. */
        void refresh() {
            var ids = jdbc.queryForList("select resource_id from iam.resource_policies where organization_id = ?", UUID.class, org);
            graph.refreshPaths(ids);
            graph.refreshDependencies(jdbc.queryForList("select id from iam.secured_resources where organization_id = ?",
                    UUID.class, org));
        }

        SessionContext session(UUID seat) {
            var person = seatPeople.get(seat);
            return new SessionContext(org, person.account(), person.employment(), person.number(), "P" + person.number(),
                    seat, 0);
        }

        List<SessionContext> sessions() {
            return seats.stream().map(this::session).toList();
        }
    }
}
