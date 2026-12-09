// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import java.net.http.HttpClient;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

/** 시나리오 단계 · 지식: 결재, 개정, 배포와 배포 실패 재시도. */
final class KnowledgeSteps extends ScenarioSteps {
    KnowledgeSteps(FlowSupport test) {
        super(test);
    }

    void exerciseKnowledgeAndDistribution(HttpClient client, String cookie, Csrf token, UUID source,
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

    /** A failing recipient is recorded and skipped; a failing run is retried later instead of blocking the queue. */
    void exerciseDeliveryFailures(HttpClient client, String cookie, Csrf token, UUID distribution, UUID actor)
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

    void exerciseKnowledgeApproval(HttpClient client, String cookie, Csrf token, UUID source) throws Exception {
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
    void exerciseImprovementRevision(HttpClient client, String cookie, Csrf token, String reviewCookie,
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
}
