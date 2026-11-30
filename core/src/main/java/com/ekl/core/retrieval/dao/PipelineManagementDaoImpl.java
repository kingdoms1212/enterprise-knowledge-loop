// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.retrieval.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.retrieval.PipelineManagement;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PipelineManagementDaoImpl implements PipelineManagementDao {
    private final JdbcClient jdbc;

    PipelineManagementDaoImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> active(UUID organization) {
        return jdbc.sql("select pipeline_version_id from ops.active_pipeline where organization_id = :org")
                .param("org", organization).query(UUID.class).optional();
    }

    @Override
    public List<PipelineManagement.Version> versions() {
        return jdbc.sql("select id, code, search_backend from ops.pipeline_versions order by created_at desc, id desc limit 100")
                .query((r, i) -> new PipelineManagement.Version(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
    }

    @Override
    public List<PipelineManagement.Run> runs(UUID organization) {
        return jdbc.sql("""
                select run.id, run.pipeline_version_id, s.task, s.split, run.verdict, run.acl_leak_count,
                       run.security_passed, run.finished_at, run.metrics::text, run.gate_criteria::text
                  from eval.eval_runs run join eval.eval_sets s on s.id = run.eval_set_id
                  join iam.users u on u.id = run.started_by and u.organization_id = :org
                 order by run.started_at desc, run.id desc limit 100
                """).param("org", organization).query((r, i) -> new PipelineManagement.Run(r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class), r.getString(3), r.getString(4), r.getString(5),
                        r.getObject(6, Integer.class), r.getObject(7, Boolean.class), r.getObject(8, OffsetDateTime.class),
                        r.getString(9), r.getString(10))).list();
    }

    @Override
    public List<PipelineManagement.History> history(UUID organization) {
        return jdbc.sql("""
                select id, pipeline_version_id, previous_pipeline_version_id, kind, gate_eval_run_id, reason, created_at
                  from ops.pipeline_activations where organization_id = :org order by created_at desc, id desc limit 100
                """).param("org", organization).query((r, i) -> new PipelineManagement.History(r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class), r.getObject(3, UUID.class), r.getString(4),
                        r.getObject(5, UUID.class), r.getString(6), r.getObject(7, OffsetDateTime.class))).list();
    }

    @Override
    public boolean hasGate(UUID organization, UUID version, UUID run) {
        return jdbc.sql("""
                select exists (
                    select 1 from eval.eval_runs r join eval.eval_sets s on s.id = r.eval_set_id
                    join iam.users u on u.id = r.started_by and u.organization_id = :org
                    join ops.pipeline_versions p on p.id = r.pipeline_version_id and p.search_backend = 'PGVECTOR_FTS'
                    where r.id = :run and p.id = :version and s.split = 'HOLDOUT' and r.verdict = 'PASS'
                     and r.acl_leak_count = 0 and r.security_passed and r.gate_criteria is not null and r.finished_at is not null)
                """).param("org", organization).param("version", version).param("run", run).query(Boolean.class).single();
    }

    @Override
    public boolean wasActivated(UUID organization, UUID version) {
        return jdbc.sql("""
                select exists (select 1 from ops.pipeline_activations
                                where organization_id = :org and pipeline_version_id = :version and kind = 'ACTIVATE')
                """).param("org", organization).param("version", version).query(Boolean.class).single();
    }

    @Override
    public UUID switchTo(SessionContext session, UUID version, UUID previous, UUID run, String reason) {
        var event = jdbc.sql("""
                insert into ops.pipeline_activations (organization_id, pipeline_version_id, previous_pipeline_version_id,
                    kind, gate_eval_run_id, reason, actor_account_id)
                values (:org, :version, :previous, :kind, :run, :reason, :actor) returning id
                """).param("org", session.organizationId()).param("version", version).param("previous", previous)
                .param("kind", run == null ? "ROLLBACK" : "ACTIVATE").param("run", run).param("reason", reason)
                .param("actor", session.accountId()).query(UUID.class).single();
        jdbc.sql("""
                insert into ops.active_pipeline (organization_id, pipeline_version_id, switched_by, activation_id)
                values (:org, :version, :actor, :activation)
                on conflict (organization_id) do update set pipeline_version_id = excluded.pipeline_version_id,
                    switched_at = now(), switched_by = excluded.switched_by, activation_id = excluded.activation_id
                """).param("org", session.organizationId()).param("version", version)
                .param("actor", session.accountId()).param("activation", event).update();
        return event;
    }

    @Override
    public void enqueueReindex(SessionContext session) {
        jdbc.sql("""
                with published as (
                    select 'DOCUMENT' as kind, r.id as resource, d.published_version_id as version, 'PipelineDocumentReindex' as event
                      from iam.secured_resources r join intake.documents d on d.id = r.id
                     where r.organization_id = :org and d.disposed_at is null and d.published_version_id is not null
                    union all
                    select 'KNOWLEDGE_VERSION', r.id, r.id, 'PipelineKnowledgeReindex'
                      from iam.secured_resources r join knowledge.knowledge_versions v on v.id = r.id
                     where r.organization_id = :org and v.state = 'PUBLISHED'
                )
                insert into ops.outbox (aggregate_type, aggregate_id, aggregate_revision, event_type, payload)
                select p.kind, p.resource, coalesce((select max(o.aggregate_revision) from ops.outbox o
                  where o.aggregate_type = p.kind and o.aggregate_id = p.resource and o.event_type = p.event), -1) + 1,
                  p.event, jsonb_build_object('version_id', p.version, 'actor_id', cast(:actor as uuid))
                from published p on conflict do nothing
                """).param("org", session.organizationId()).param("actor", session.accountId()).update();
    }
}
