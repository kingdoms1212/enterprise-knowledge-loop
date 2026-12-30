// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유·감사 기록)
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 사용 중 파이프라인·전환 이력·분류 방식 이력의 소유 DAO(대기열은 OutboxDao, 현재 색인은 DocumentDao·KnowledgeDao, 부서 담당은 DirectoryDao, 감사는 AuditDao)
package com.ekl.core.retrieval.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.ekl.core.retrieval.ActivePipeline;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.PipelineManagement;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PipelineManagementDaoImpl extends BaseDao<ActivePipeline> implements PipelineManagementDao {
    private final JdbcClient jdbc;

    PipelineManagementDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.active_pipeline", ActivePipeline.class).open().id(null).version(null)
                .owns("ops.pipeline_activations", "ops.triage_prompt_activations"));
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
                    where r.id = :run and p.id = :version and s.split = 'HOLDOUT' and s.task = 'ACL_LEAK' and r.verdict = 'PASS'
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
    public Optional<String> activeTriagePrompt(UUID organization) {
        // The latest row decides; a RULES row has no prompt (keyword rule), like having no row at all.
        return jdbc.sql("""
                select prompt_id from ops.triage_prompt_activations where organization_id = :org
                 order by created_at desc, id desc limit 1
                """).param("org", organization).query((rs, i) -> Optional.ofNullable(rs.getString(1))).optional()
                .flatMap(prompt -> prompt);
    }

    @Override
    public List<PipelineManagement.TriageHistory> triageHistory(UUID organization) {
        return jdbc.sql("""
                select id, prompt_id, previous_prompt_id, kind, gate_eval_run_id, reason, created_at
                  from ops.triage_prompt_activations where organization_id = :org order by created_at desc, id desc limit 100
                """).param("org", organization).query((r, i) -> new PipelineManagement.TriageHistory(r.getObject(1, UUID.class),
                        r.getString(2), r.getString(3), r.getString(4), r.getObject(5, UUID.class), r.getString(6),
                        r.getObject(7, OffsetDateTime.class))).list();
    }

    @Override
    public boolean hasTriageGate(UUID organization, String prompt, UUID run) {
        return jdbc.sql("""
                select exists (
                    select 1 from eval.eval_runs r join eval.eval_sets s on s.id = r.eval_set_id
                    join iam.users u on u.id = r.started_by and u.organization_id = :org
                    where r.id = :run and r.triage_prompt_id = :prompt and s.task = 'CLASSIFY' and s.split = 'HOLDOUT'
                      and r.verdict = 'PASS' and r.security_passed and r.gate_criteria is not null
                      and r.finished_at is not null)
                """).param("org", organization).param("prompt", prompt).param("run", run).query(Boolean.class).single();
    }

    @Override
    public boolean wasTriageActivated(UUID organization, String prompt) {
        return jdbc.sql("""
                select exists (select 1 from ops.triage_prompt_activations
                                where organization_id = :org and prompt_id = :prompt and kind = 'ACTIVATE')
                """).param("org", organization).param("prompt", prompt).query(Boolean.class).single();
    }

    @Override
    public UUID switchTriage(SessionContext session, String prompt, String previous, UUID run, String reason) {
        var kind = prompt == null ? "RULES" : run == null ? "ROLLBACK" : "ACTIVATE";
        var id = jdbc.sql("""
                insert into ops.triage_prompt_activations (organization_id, prompt_id, previous_prompt_id, kind,
                    gate_eval_run_id, reason, actor_account_id)
                values (:org, :prompt, :previous, :kind, :run, :reason, :actor) returning id
                """).param("org", session.organizationId()).param("prompt", prompt).param("previous", previous)
                .param("kind", kind).param("run", run).param("reason", reason)
                .param("actor", session.accountId()).query(UUID.class).single();
        return id;
    }

    @Override
    public List<PipelineManagement.TriageDepartment> triageDepartments(UUID organization) {
        return jdbc.sql("""
                select id, name, duty from iam.departments where organization_id = :org and active order by name, id
                """).param("org", organization).query((r, i) -> new PipelineManagement.TriageDepartment(
                        r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
    }

}
