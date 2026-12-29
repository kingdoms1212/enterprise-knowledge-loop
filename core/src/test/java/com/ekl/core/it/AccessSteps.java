// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import java.net.http.HttpClient;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import static org.assertj.core.api.Assertions.assertThat;

/** 시나리오 단계 · 문서 접근: 볼 수 있는 사람이 없는 자료, 로그인 잠금, 게시자 발령, 긴급 열람, 조직 승계. */
final class AccessSteps extends ScenarioSteps {
    AccessSteps(FlowSupport test) {
        super(test);
    }

    void exerciseNoReader(HttpClient client, String cookie, Csrf token, UUID document) throws Exception {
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

    /** Repeated failures lock sign-in for the employee number, existing or not, without revealing which. */
    void exerciseLoginThrottle(HttpClient client, UUID organization) throws Exception {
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

    /** The uploader's other assignment can read the document but must not publish or withdraw it. */
    void exercisePublisherAssignment(HttpClient client, UUID document, String unpublish) throws Exception {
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
            // [S082] A reader who may not publish the document may not set its category either.
            assertThat(authRequest(client, "POST", "/api/v1/documents/" + document + "/category",
                    "{\"category\":\"POLICY\",\"expected_category\":\"INCIDENT\"}", other, otherToken).statusCode())
                    .isEqualTo(403);
            assertThat(authRequest(client, "DELETE", "/api/v1/sessions/current", null, other, otherToken).statusCode())
                    .isEqualTo(204);
        } finally {
            jdbc.update("update iam.role_bindings set status = 'REVOKED' where id = ?", binding);
            jdbc.update("update iam.resource_policies set acl_id = ? where resource_id = ?", original, document);
        }
    }

    void exerciseEmergencyAccess(HttpClient client, String cookie, Csrf token, UUID document) throws Exception {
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

    void exerciseSuccession(HttpClient client, String cookie, Csrf token) throws Exception {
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
}
