// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안 원안: 작업 임대, 이슈 기록 자료, AI 결과 기록과 초안 출처
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.RequestedDraft;
import java.util.Optional;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueKnowledgeDaoImpl extends BaseDao<KnowledgeVersionSummary> implements IssueKnowledgeDao {
    private final JdbcClient jdbc;

    /** Long enough for one model call (55 s deadline) and the two short transactions around it. */
    private static final String LEASE = "120 seconds";

    IssueKnowledgeDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ClosedCase> lock(UUID organization, UUID id) {
        return jdbc.sql("""
                select c.title, c.id, c.handler_id, c.department_id, p.classification_level, c.row_version, c.state,
                       c.close_type, c.close_note, c.current_decision_id, o.id, o.result, o.summary,
                       o.applicability, o.limitations
                  from casework.issues c join iam.resource_policies p on p.resource_id = c.id
                  left join lateral (
                    select id, result, summary, applicability, limitations from casework.outcomes
                     where issue_id = c.id and decision_id = c.current_decision_id and state <> 'INVALIDATED'
                     order by row_version desc, id limit 1
                  ) o on true
                 where c.organization_id = :org and c.id = :id and not p.blocked for update of c, p
                """).param("org", organization).param("id", id).query((r, i) ->
                new ClosedCase(r.getString(1), r.getObject(2, UUID.class), r.getObject(3, UUID.class),
                        r.getObject(4, UUID.class), r.getObject(5, Integer.class), r.getLong(6), r.getString(7),
                        r.getString(8), r.getString(9), r.getObject(10, UUID.class), r.getObject(11, UUID.class),
                        r.getString(12), r.getString(13), r.getString(14), r.getString(15))).optional();
    }

    @Override
    public Optional<NewKnowledge.Created> draft(UUID id) {
        return jdbc.sql("""
                select v.knowledge_id, v.id from knowledge.issue_draft_origins origin
                  join knowledge.knowledge_versions v on v.id = origin.version_id where origin.issue_id = :id
                """).param("id", id).query((r, i) -> new NewKnowledge.Created(r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class))).optional();
    }

    @Override
    public void register(UUID id, UUID version) {
        register(id, version, "TEMPLATE", null);
    }

    @Override
    public void register(UUID id, UUID version, String draftedBy, UUID analysis) {
        jdbc.sql("""
                insert into knowledge.issue_draft_origins (issue_id, version_id, drafted_by, ai_analysis_id)
                values (:id, :version, :by, :analysis)
                """).param("id", id).param("version", version).param("by", draftedBy).param("analysis", analysis)
                .update();
    }

    @Override
    public void requested(UUID id, UUID actor) {
        jdbc.sql("""
                update casework.issues set knowledge_requested = true, knowledge_requested_by = :actor,
                    knowledge_requested_at = now(), row_version = row_version + 1
                  where id = :id and not knowledge_requested
                """).param("id", id).param("actor", actor).update();
        jdbc.sql("""
                update ops.outbox set state = 'SUCCEEDED', finished_at = now(), last_error_code = null
                 where aggregate_id = :id and aggregate_type = 'ISSUE' and event_type = 'KnowledgeDraftRequested'
                   and state in ('PENDING', 'FAILED', 'RETRY_WAIT')
                """).param("id", id).update();
    }

    @Override
    public void requireApplicability(UUID outcome, String applicability) {
        jdbc.sql("""
                update casework.outcomes set applicability = :scope, row_version = row_version + 1
                 where id = :id and state = 'DRAFT' and nullif(btrim(applicability), '') is null
                """).param("id", outcome).param("scope", applicability).update();
    }

    @Override
    public UUID outcome(ClosedCase source, String applicability) {
        return jdbc.sql("""
                insert into casework.outcomes (issue_id, decision_id, result, summary, applicability)
                values (:issueId, :decision, 'NO_ACTION', :summary, :applicability) returning id
                """).param("issueId", source.id()).param("decision", source.decision())
                .param("summary", source.note()).param("applicability", applicability).query(UUID.class).single();
    }

    @Override
    public Optional<RequestedDraft> claimRequested() {
        var lease = UUID.randomUUID();
        return jdbc.sql("""
                with candidate as (
                    select event_id from ops.outbox
                     where aggregate_type = 'ISSUE' and event_type = 'KnowledgeDraftRequested'
                       and ((state in ('PENDING', 'RETRY_WAIT') and available_at <= now())
                         or (state = 'RUNNING' and lease_until <= now()))
                     order by available_at, created_at, event_id limit 1 for update skip locked
                )
                update ops.outbox o set state = 'RUNNING', lease_owner = :lease,
                       lease_until = now() + cast(:duration as interval), attempts = least(o.attempts + 1, o.max_attempts)
                  from candidate c where o.event_id = c.event_id
                returning o.event_id, o.aggregate_id, o.attempts
                """).param("lease", lease.toString()).param("duration", LEASE)
                .query((r, i) -> new RequestedDraft(r.getObject(1, UUID.class), r.getObject(2, UUID.class), lease,
                        r.getInt(3))).optional();
    }

    @Override
    public boolean lockLease(RequestedDraft request) {
        return jdbc.sql("""
                select event_id from ops.outbox
                 where event_id = :id and state = 'RUNNING' and lease_owner = :lease and lease_until > now()
                 for update
                """).param("id", request.event()).param("lease", request.lease().toString())
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public Material material(UUID issue, UUID decision) {
        return jdbc.sql("""
                select i.clean_title, i.clean_text, d.decision, d.reason
                  from casework.issues i left join casework.human_decisions d on d.id = :decision and d.issue_id = i.id
                 where i.id = :issue
                """).param("issue", issue).param("decision", decision).query((r, i) -> new Material(
                        r.getString(1), r.getString(2), r.getString(3), r.getString(4))).single();
    }

    @Override
    public UUID analysis(UUID issue, UUID request, String status, String outputJson, String model, String prompt,
                         String error) {
        return jdbc.sql("""
                insert into casework.ai_analyses (issue_id, task, status, output_json, model_version_id, prompt_version,
                                                  request_id, error_code)
                values (:issue, 'KNOWLEDGE_DRAFT', :status, cast(:output as jsonb),
                        (select id from ops.model_versions where role = 'GENERATION' and name = :model and approved
                          order by created_at desc limit 1),
                        :prompt, :request, :error) returning id
                """).param("issue", issue).param("status", status).param("output", outputJson).param("model", model)
                .param("prompt", prompt).param("request", request).param("error", error).query(UUID.class).single();
    }

    @Override
    public Optional<UUID> organization(UUID issueId) {
        return jdbc.sql("select organization_id from casework.issues where id = :id").param("id", issueId)
                .query(UUID.class).optional();
    }

    @Override
    public Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler) {
        return jdbc.sql("""
                select u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                  join iam.assignments a on a.employment_id = e.id and a.organization_id = e.organization_id
                 where u.id = :handler and u.organization_id = :org and u.active and u.deactivated_at is null
                   and a.department_id = :dept and a.status = 'ACTIVE' and a.valid_from <= statement_timestamp()
                   and (a.valid_to is null or a.valid_to > statement_timestamp()) and e.status = 'ACTIVE'
                   and e.valid_from <= statement_timestamp() and (e.valid_to is null or e.valid_to > statement_timestamp())
                 order by (a.assignment_type = 'PRIMARY') desc, a.id limit 1
                """).param("handler", handler).param("org", organization).param("dept", department)
                .query((row, index) -> new SessionContext(organization, row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), row.getString(3), row.getString(4), row.getObject(5, UUID.class), 0))
                .optional();
    }

    @Override
    public void finishRequested(UUID event) {
        jdbc.sql("""
                update ops.outbox set state = 'SUCCEEDED', finished_at = now(), last_error_code = null,
                    lease_owner = null, lease_until = null
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT', 'RUNNING')
                """).param("event", event).update();
    }

    @Override
    public void failRequested(UUID event, String code) {
        jdbc.sql("""
                update ops.outbox set last_error_code = :code, lease_owner = null, lease_until = null,
                    state = case when attempts >= max_attempts then 'FAILED' else 'RETRY_WAIT' end,
                    finished_at = case when attempts >= max_attempts then now() end,
                    available_at = now() + make_interval(secs => least(300, power(2, least(attempts, 8))::int))
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT', 'RUNNING')
                """).param("event", event).param("code", code).update();
    }
}
