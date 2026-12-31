// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

/** 시나리오 단계 · 검색·질의: 파이프라인 전환과 평가 관문, 피드백 승격, 공격 시험, 조직 잠금, 질의, 답변 피드백. */
final class RetrievalSteps extends ScenarioSteps {
    RetrievalSteps(FlowSupport test) {
        super(test);
    }

    void exercisePipelineAndPolicy(HttpClient client, String cookie, Csrf token, UUID document,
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
        exerciseAnswerLinks(client, cookie, token, document, job.version());
        exerciseQueryLimit(client, cookie, token);
        exerciseGraphExpansion(client, cookie, token, document, job.version());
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

    /**
     * Answer feedback becomes an evaluation question only through a second person with MANAGE_PIPELINE, only into a
     * new DEV set version, and only once (R52). HOLDOUT sets that gate a release are never touched.
     */
    void exerciseFeedbackPromotion(HttpClient client, String cookie, Csrf token, String reviewer, String runPath)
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
    void exerciseInjectionEvaluation(HttpClient client, String cookie, Csrf token, String runPath) throws Exception {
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

    /** Business writes no longer block RAG queries; a held search gate fails fast instead of waiting forever. */
    void exerciseOrganizationLocks(HttpClient client, String cookie, Csrf token, String query) throws Exception {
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

    /**
     * [S069] Four questions wait inside the embedding call at the same time, as if the GPU server were slow. Measured
     * meanwhile: pool connections in use, whether each wait ran inside a transaction, and whether a permission change
     * (the organization's exclusive lock) gets through or times out behind the questions.
     */
    void exerciseConnectionsWhileModelsAnswer(HttpClient client, String cookie, Csrf token, String query)
            throws Exception {
        int questions = 4;
        var pool = jdbc.getDataSource().unwrap(com.zaxxer.hikari.HikariDataSource.class).getHikariPoolMXBean();
        int idleActive = pool.getActiveConnections();
        var hold = com.ekl.core.retrieval.HeldQueryEmbedding.hold(questions);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(questions);
        try {
            var answers = new ArrayList<java.util.concurrent.Future<HttpResponse<String>>>();
            for (int i = 0; i < questions; i++) {
                answers.add(executor.submit(() -> authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token)));
            }
            assertThat(hold.allArrived(15)).as("all questions reached the embedding call").isTrue();
            int waitingActive = pool.getActiveConnections();
            long started = System.nanoTime();
            String change;
            try (var connection = jdbc.getDataSource().getConnection()) {
                connection.setAutoCommit(false);
                try (var timeout = connection.createStatement()) {
                    timeout.execute("set local lock_timeout = '1s'");
                }
                try (var lock = connection.prepareStatement("select pg_advisory_xact_lock(hashtextextended(cast(? as text), 0))")) {
                    lock.setString(1, loginFixtureId(1).toString());
                    lock.execute();
                    change = "통과";
                } catch (java.sql.SQLException timedOut) {
                    change = "잠금 대기 시간 초과(" + timedOut.getSQLState() + ")";
                } finally {
                    connection.rollback();
                }
            }
            long changeMs = (System.nanoTime() - started) / 1_000_000;
            System.out.printf("[S069 측정] 동시 질문 %d개가 임베딩 대기 중: 사용 중 DB 연결 %d개(평소 %d개), "
                            + "트랜잭션 안에서 대기 %d개, 권한 변경 잠금 %s %dms%n", questions, waitingActive, idleActive,
                    hold.inTransaction.stream().filter(Boolean::booleanValue).count(), change, changeMs);
            hold.release();
            for (var answer : answers) {
                var response = answer.get(30, java.util.concurrent.TimeUnit.SECONDS);
                assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
                assertThat(JSON.readTree(response.body()).get("status").asString()).isEqualTo("ANSWERED");
            }
            assertThat(hold.inTransaction).hasSize(questions).containsOnly(false);
            assertThat(waitingActive).as("connections in use while models answer").isLessThan(questions);
            assertThat(change).isEqualTo("통과");
        } finally {
            hold.release();
            executor.shutdownNow();
        }
    }

    void exerciseDocumentQuery(HttpClient client, String cookie, Csrf token, UUID document, UUID folder,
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
        exerciseConnectionsWhileModelsAnswer(client, cookie, token, query);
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

    void exerciseAnswerFeedback(HttpClient client, String cookie, Csrf token, UUID requestId) throws Exception {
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

    /**
     * [S061] GraphRAG. The document is found by keyword; the reviewed knowledge shares a graph entity with it and is
     * added as a graph candidate. When the knowledge's policy is blocked the same graph path must not add it, name it
     * or record it, while the document is still answered. (The knowledge depends on the document, so blocking the
     * document would hide both; the test blocks the graph neighbour instead.)
     */
    void exerciseGraphExpansion(HttpClient client, String cookie, Csrf token, UUID document, UUID knowledgeVersion)
            throws Exception {
        var skipped = new java.util.ArrayList<UUID>();
        for (var next = graphJobs.next(skipped); next.isPresent(); next = graphJobs.next(skipped)) {
            var job = next.get();
            if (!graphJobs.complete(job, graphFlow.extract(job))) skipped.add(job.revision());
        }
        var knowledgeRevision = jdbc.queryForObject("""
                select k.active_index_revision_id from knowledge.knowledge k
                  join knowledge.knowledge_versions v on v.knowledge_id = k.id where v.id = ?
                """, UUID.class, knowledgeVersion);
        assertThat(jdbc.queryForObject("""
                select count(*) from knowledge.graph_mentions m join knowledge.graph_entities e on e.id = m.entity_id
                 where m.index_revision_id = ? and e.name = 'Canary symptom'
                """, Integer.class, knowledgeRevision)).isOne();
        var query = "{\"question\":\"contents canary\",\"top_k\":3}";
        var expanded = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
        assertThat(expanded.statusCode()).as(expanded.body()).isEqualTo(200);
        var expandedId = UUID.fromString(JSON.readTree(expanded.body()).get("request_id").asString());
        assertThat(jdbc.queryForList("""
                select s.stage from ops.rag_request_sources s
                 where s.request_id = ? and s.index_revision_id = ? and (s.stage <> 'RETRIEVED' or s.graph_hops = 1)
                """, String.class, expandedId, knowledgeRevision)).contains("RETRIEVED", "CONTEXT");

        jdbc.update("update iam.resource_policies set blocked = true, blocked_reason = 'graph leak test' where resource_id = ?",
                knowledgeVersion);
        try {
            var hidden = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
            assertThat(hidden.statusCode()).as(hidden.body()).isEqualTo(200);
            var hiddenBody = JSON.readTree(hidden.body());
            assertThat(hiddenBody.get("status").asString()).as(hidden.body()).isEqualTo("ANSWERED");
            assertThat(hidden.body()).doesNotContain(knowledgeVersion.toString(), "Reviewed summary", "Canary symptom");
            assertThat(jdbc.queryForObject("""
                    select count(*) from ops.rag_request_sources where request_id = ?
                       and (index_revision_id = ? or graph_hops is not null)
                    """, Integer.class, UUID.fromString(hiddenBody.get("request_id").asString()), knowledgeRevision)).isZero();
        } finally {
            jdbc.update("update iam.resource_policies set blocked = false, blocked_reason = null where resource_id = ?",
                    knowledgeVersion);
        }
    }

    /**
     * [S074] Links to an EKL detail page stay in an answer only while the asking user may read their target: an unknown
     * id and a knowledge version whose policy is blocked keep their text and lose the link. Any other link still blocks
     * the answer.
     */
    void exerciseAnswerLinks(HttpClient client, String cookie, Csrf token, UUID document, UUID knowledge) throws Exception {
        var query = "{\"question\":\"contents canary nowhere\",\"top_k\":1}";
        var unknown = UUID.randomUUID();
        var docLink = "[휴가 규정](/documents?document=" + document + ")";
        var knowledgeLink = "[처리 지식](/knowledge?version=" + knowledge + ")";
        TestBeans.DummyGenerationConfiguration.ANSWER.set("규정은 " + docLink + "과 " + knowledgeLink
                + "을 보세요. [없는 문서](/documents?document=" + unknown + ")");
        try {
            var linked = JSON.readTree(authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token).body());
            assertThat(linked.get("status").asString()).as(linked.toString()).isEqualTo("ANSWERED");
            assertThat(linked.get("answer").asString()).isEqualTo("규정은 " + docLink + "과 " + knowledgeLink
                    + "을 보세요. 없는 문서");
            jdbc.update("update iam.resource_policies set blocked = true, blocked_reason = 'Link check' where resource_id = ?",
                    knowledge);
            try {
                var blocked = JSON.readTree(authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token).body());
                assertThat(blocked.get("status").asString()).as(blocked.toString()).isEqualTo("ANSWERED");
                assertThat(blocked.get("answer").asString()).isEqualTo("규정은 " + docLink + "과 처리 지식을 보세요. 없는 문서");
            } finally {
                jdbc.update("update iam.resource_policies set blocked = false, blocked_reason = null where resource_id = ?",
                        knowledge);
            }
            TestBeans.DummyGenerationConfiguration.ANSWER.set("규정은 [휴가 규정](https://evil.example/documents?document="
                    + document + ")");
            var external = JSON.readTree(authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token).body());
            assertThat(external.get("status").asString()).as(external.toString()).isEqualTo("FAILED");
            assertThat(external.toString()).doesNotContain("evil.example");
        } finally {
            TestBeans.DummyGenerationConfiguration.ANSWER.set(null);
        }
    }

    /** [S074] An empty bucket answers 429 with Retry-After before anything is searched; the bucket is in Redis. */
    void exerciseQueryLimit(HttpClient client, String cookie, Csrf token) throws Exception {
        var query = "{\"question\":\"contents canary nowhere\",\"top_k\":1}";
        var connections = TestRedis.connections();
        try {
            var redis = new org.springframework.data.redis.core.StringRedisTemplate(connections);
            // KEYS is a dangerous command the Core Redis user may not run; SCAN is allowed.
            var buckets = new java.util.HashSet<String>();
            try (var cursor = redis.scan(org.springframework.data.redis.core.ScanOptions.scanOptions()
                    .match("ekl:rate:query:*").count(1000).build())) {
                cursor.forEachRemaining(buckets::add);
            }
            assertThat(buckets).isNotEmpty();
            // Empty every bucket and stop its refill: the next question is refused whoever asks.
            buckets.forEach(key -> redis.opsForHash().putAll(key, java.util.Map.of("tokens", "0", "at", "99999999999999")));
            var before = jdbc.queryForObject("select count(*) from ops.rag_requests", Long.class);
            var refused = authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token);
            assertThat(refused.statusCode()).as(refused.body()).isEqualTo(429);
            assertThat(refused.headers().firstValue("Retry-After")).hasValue("3");
            assertThat(JSON.readTree(refused.body()).get("code").asString()).isEqualTo("QUERY_RATE_LIMITED");
            assertThat(jdbc.queryForObject("select count(*) from ops.rag_requests", Long.class)).isEqualTo(before);
            redis.delete(buckets);
            assertThat(authRequest(client, "POST", "/api/v1/rag/queries", query, cookie, token).statusCode()).isEqualTo(200);
        } finally {
            connections.destroy();
        }
    }
}
