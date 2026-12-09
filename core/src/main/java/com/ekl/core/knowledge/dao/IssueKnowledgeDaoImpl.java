// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.RequestedDraft;
import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueKnowledgeDaoImpl implements IssueKnowledgeDao {
    private final JdbcClient jdbc;

    IssueKnowledgeDaoImpl(JdbcClient jdbc) { this.jdbc = jdbc; }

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
        jdbc.sql("insert into knowledge.issue_draft_origins (issue_id, version_id) values (:id, :version)")
                .param("id", id).param("version", version).update();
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
        return jdbc.sql("""
                select event_id, aggregate_id from ops.outbox
                 where aggregate_type = 'ISSUE' and event_type = 'KnowledgeDraftRequested'
                   and state in ('PENDING', 'RETRY_WAIT') and available_at <= now()
                 order by available_at, created_at, event_id limit 1
                """).query((r, i) -> new RequestedDraft(r.getObject(1, UUID.class), r.getObject(2, UUID.class))).optional();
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
                update ops.outbox set state = 'SUCCEEDED', attempts = attempts + 1, finished_at = now(),
                    last_error_code = null where event_id = :event and state in ('PENDING', 'RETRY_WAIT')
                """).param("event", event).update();
    }

    @Override
    public void failRequested(UUID event, String code) {
        jdbc.sql("""
                update ops.outbox set attempts = attempts + 1, last_error_code = :code,
                    state = case when attempts + 1 >= max_attempts then 'FAILED' else 'RETRY_WAIT' end,
                    finished_at = case when attempts + 1 >= max_attempts then now() end,
                    available_at = now() + make_interval(secs => least(300, power(2, least(attempts + 1, 8))::int))
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT')
                """).param("event", event).param("code", code).update();
    }
}
