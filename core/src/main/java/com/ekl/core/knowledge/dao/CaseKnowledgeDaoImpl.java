package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;
import com.ekl.core.knowledge.NewKnowledge;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CaseKnowledgeDaoImpl implements CaseKnowledgeDao {
    private final JdbcClient jdbc;

    CaseKnowledgeDaoImpl(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<ClosedCase> lock(UUID organization, UUID id) {
        return jdbc.sql("""
                select c.id, c.handler_id, c.department_id, p.classification_level, c.row_version, c.state,
                       c.close_type, c.close_note, c.current_decision_id, o.id, o.result, o.summary,
                       o.applicability, o.limitations
                  from casework.cases c join iam.resource_policies p on p.resource_id = c.id
                  left join lateral (
                    select id, result, summary, applicability, limitations from casework.outcomes
                     where case_id = c.id and decision_id = c.current_decision_id and state <> 'INVALIDATED'
                     order by row_version desc, id limit 1
                  ) o on true
                 where c.organization_id = :org and c.id = :id and not p.blocked for update of c, p
                """).param("org", organization).param("id", id).query((r, i) ->
                new ClosedCase(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getObject(3, UUID.class),
                        r.getObject(4, Integer.class), r.getLong(5), r.getString(6), r.getString(7),
                        r.getString(8), r.getObject(9, UUID.class), r.getObject(10, UUID.class), r.getString(11),
                        r.getString(12), r.getString(13), r.getString(14))).optional();
    }

    @Override
    public Optional<NewKnowledge.Created> draft(UUID id) {
        return jdbc.sql("""
                select v.knowledge_id, v.id from knowledge.case_draft_origins origin
                  join knowledge.knowledge_versions v on v.id = origin.version_id where origin.case_id = :id
                """).param("id", id).query((r, i) -> new NewKnowledge.Created(r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class))).optional();
    }

    @Override
    public void register(UUID id, UUID version) {
        jdbc.sql("insert into knowledge.case_draft_origins (case_id, version_id) values (:id, :version)")
                .param("id", id).param("version", version).update();
    }

    @Override
    public void requested(UUID id, UUID actor) {
        jdbc.sql("""
                update casework.cases set knowledge_requested = true, knowledge_requested_by = :actor,
                    knowledge_requested_at = now(), row_version = row_version + 1
                  where id = :id and not knowledge_requested
                """).param("id", id).param("actor", actor).update();
        jdbc.sql("""
                update ops.outbox set state = 'SUCCEEDED', finished_at = now(), last_error_code = null
                 where aggregate_id = :id and aggregate_type = 'CASE' and event_type = 'KnowledgeDraftRequested'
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
                insert into casework.outcomes (case_id, decision_id, result, summary, applicability)
                values (:caseId, :decision, 'NO_ACTION', :summary, :applicability) returning id
                """).param("caseId", source.id()).param("decision", source.decision())
                .param("summary", source.note()).param("applicability", applicability).query(UUID.class).single();
    }
}
