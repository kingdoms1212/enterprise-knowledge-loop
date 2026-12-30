// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S024] 2026-11-29 지식화를 종결 옵션으로
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.issue.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;
import org.springframework.http.HttpStatus;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.issue.IssueSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
class IssueCommandDaoImpl extends BaseDao<IssueSummary> implements IssueCommandDao {
    private final JdbcClient jdbc;

    IssueCommandDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("casework.issues", IssueSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public boolean handlerInDepartment(UUID organization, UUID department, UUID handler) {
        return jdbc.sql("""
                select exists (
                    select 1 from iam.users u join iam.employments e on e.person_id = u.person_id
                         and e.organization_id = u.organization_id
                     join iam.assignments a on a.employment_id = e.id and a.organization_id = e.organization_id
                    where u.id = :handler and u.organization_id = :org and u.active and u.deactivated_at is null
                      and a.department_id = :dept and a.status = 'ACTIVE' and a.valid_from <= now()
                      and (a.valid_to is null or a.valid_to > now()) and e.status = 'ACTIVE'
                      and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now()))
                """).param("handler", handler).param("org", organization).param("dept", department)
                .query(Boolean.class).single();
    }

    @Override
    public void confirmTriage(SessionContext session, TriagedIssue issue, String fromState) {
        int updated = jdbc.sql("""
                update casework.issues set state = 'OPEN', handler_id = :handler, department_id = :dept,
                    type_final = :type, urgency_final = :urgency, triage_override_reason = :reason,
                    triaged_by = :actor, triaged_at = now(), row_version = row_version + 1
                 where id = :id and organization_id = :org and row_version = :version
                   and state in ('ANALYZED', 'ANALYSIS_FAILED')
                """).param("id", issue.id()).param("org", session.organizationId()).param("handler", issue.handler())
                .param("dept", issue.department()).param("type", issue.type()).param("urgency", issue.urgency())
                .param("reason", issue.overrideReason()).param("actor", session.accountId())
                .param("version", issue.version()).update();
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        jdbc.sql("""
                insert into casework.issue_assignments (issue_id, handler_id, assigned_by)
                values (:id, :handler, :actor)
                """).param("id", issue.id()).param("handler", issue.handler()).param("actor", session.accountId()).update();
        jdbc.sql("""
                insert into casework.issue_state_transitions (issue_id, from_state, to_state, actor_id, reason)
                values (:id, :from, 'OPEN', :actor, :reason)
                """).param("id", issue.id()).param("from", fromState).param("actor", session.accountId())
                .param("reason", issue.overrideReason()).update();
    }

    @Override
    public Optional<LinkTarget> linkTarget(UUID organization, UUID id) {
        return jdbc.sql("""
                select id, state, closed_reason from casework.issues where id = :id and organization_id = :org for share
                """).param("id", id).param("org", organization)
                .query((rs, i) -> new LinkTarget(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).optional();
    }

    @Override
    public boolean activeLink(UUID from, UUID to, String type) {
        return jdbc.sql("""
                select exists (select 1 from casework.issue_links where removed_at is null and link_type = :type
                   and ((from_issue_id = :from and to_issue_id = :to)
                        or (:type in ('RELATES_TO') and from_issue_id = :to and to_issue_id = :from)))
                """).param("from", from).param("to", to).param("type", type).query(Boolean.class).single();
    }

    @Override
    public UUID addLink(SessionContext session, UUID from, UUID to, String type, String note) {
        return jdbc.sql("""
                insert into casework.issue_links (organization_id, from_issue_id, to_issue_id, link_type, note, created_by)
                values (:org, :from, :to, :type, :note, :actor) returning id
                """).param("org", session.organizationId()).param("from", from).param("to", to).param("type", type)
                .param("note", note).param("actor", session.accountId()).query(UUID.class).single();
    }

    @Override
    public Optional<UUID> removableLink(UUID organization, UUID issue, UUID link) {
        return jdbc.sql("""
                select id from casework.issue_links where id = :link and organization_id = :org and removed_at is null
                   and (from_issue_id = :issue or to_issue_id = :issue) and link_type <> 'DUPLICATE_OF'
                 for update
                """).param("link", link).param("org", organization).param("issue", issue).query(UUID.class).optional();
    }

    @Override
    public void removeLink(UUID link, UUID actor, String reason) {
        jdbc.sql("""
                update casework.issue_links set removed_at = now(), removed_by = :actor, removed_reason = :reason
                 where id = :id and removed_at is null
                """).param("id", link).param("actor", actor).param("reason", reason).update();
    }

    @Override
    public void closeDuplicate(UUID id, String state, long version, UUID actor, String note) {
        int updated = jdbc.sql("""
                update casework.issues set state = 'CLOSED', closed_reason = 'DUPLICATE', close_note = :note,
                    row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("id", id).param("note", note).param("version", version).update();
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        transition(id, state, "CLOSED", actor, note);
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
    public void setKnowledge(UUID issueId, long version, boolean enabled, UUID actor) {
        jdbc.sql("""
                update casework.issues set knowledge_requested = :enabled,
                    knowledge_requested_by = case when :enabled then cast(:actor as uuid) end,
                    knowledge_requested_at = case when :enabled then now() end, row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("enabled", enabled).param("actor", actor).param("id", issueId).param("version", version).update();
    }

    @Override
    public void bumpVersion(UUID issueId) {
        jdbc.sql("update casework.issues set row_version = row_version + 1 where id = :id")
                .param("id", issueId).update();
    }

    @Override
    public Optional<LockedIssue> lock(UUID organization, UUID id) {
        return jdbc.sql("""
                select c.department_id, c.state, c.current_decision_id, c.knowledge_requested, c.row_version
                from casework.issues c join iam.resource_policies p on p.resource_id = c.id
                where c.id = :id and c.organization_id = :org for update of c, p
                """).param("org", organization).param("id", id)
                .query((row, index) -> new LockedIssue(row.getObject(1, UUID.class), row.getString(2),
                        row.getObject(3, UUID.class), row.getBoolean(4), row.getLong(5))).optional();
    }

    @Override
    public Optional<HandlerContext> handlerContext(UUID organization, UUID issueId) {
        return jdbc.sql("""
                select department_id, handler_id, state from casework.issues
                 where id = :id and organization_id = :org
                """).param("id", issueId).param("org", organization)
                .query((row, index) -> new HandlerContext(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getString(3))).optional();
    }

    @Override
    public List<IssueChange.HandlerOption> handlers(UUID organization, UUID department) {
        return jdbc.sql("""
                select distinct u.id, u.display_name from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                  join iam.assignments a on a.employment_id = e.id and a.organization_id = e.organization_id
                 where u.organization_id = :org and u.active and u.deactivated_at is null
                   and a.department_id = :department and a.status = 'ACTIVE'
                   and a.valid_from <= statement_timestamp() and (a.valid_to is null or a.valid_to > statement_timestamp())
                   and e.status = 'ACTIVE' and e.valid_from <= statement_timestamp()
                   and (e.valid_to is null or e.valid_to > statement_timestamp())
                 order by u.display_name, u.id
                """).param("org", organization).param("department", department)
                .query((row, index) -> new IssueChange.HandlerOption(row.getObject(1, UUID.class), row.getString(2))).list();
    }

    @Override
    public void changeHandler(UUID issueId, UUID handler, UUID actor, String reason) {
        jdbc.sql("update casework.issues set handler_id = :handler, row_version = row_version + 1 where id = :id")
                .param("handler", handler).param("id", issueId).update();
        jdbc.sql("""
                insert into casework.issue_assignments (issue_id, handler_id, assigned_by, reason)
                values (:id, :handler, :actor, :reason)
                """).param("id", issueId).param("handler", handler).param("actor", actor).param("reason", reason).update();
    }

    @Override
    public boolean validAnalysis(UUID id, UUID analysis) {
        return jdbc.sql("""
                select id from casework.ai_analyses where id = :analysis and issue_id = :id and status = 'SUCCEEDED'
                """).param("id", id).param("analysis", analysis).query(UUID.class).optional().isPresent();
    }

    @Override
    public boolean unfinishedTasks(UUID id) {
        return jdbc.sql("""
                select exists (select 1 from casework.issue_department_tasks
                  where issue_id = :id and required and status not in ('COMPLETED', 'CANCELLED'))
                """).param("id", id).query(Boolean.class).single();
    }

    @Override
    public UUID addDecision(UUID id, UUID actor, UUID previous, UUID analysis, String decision, String reason) {
        return jdbc.sql("""
                insert into casework.human_decisions (issue_id, revision_no, supersedes_id, analysis_id,
                    decision, reason, decided_by)
                values (:id, (select coalesce(max(revision_no), 0) + 1 from casework.human_decisions where issue_id = :id),
                    :previous, :analysis, :decision, :reason, :actor)
                returning id
                """).param("id", id).param("actor", actor).param("previous", previous).param("analysis", analysis)
                .param("decision", decision).param("reason", reason).query(UUID.class).single();
    }

    @Override
    public void recordDecision(UUID id, LockedIssue row, UUID decision, UUID actor) {
        var next = "IN_ACTION".equals(row.state()) ? "IN_ACTION" : "DECIDED";
        jdbc.sql("""
                update casework.issues set current_decision_id = :decision, state = :state, row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("id", id).param("decision", decision).param("state", next)
                .param("version", row.version()).update();
        if (!next.equals(row.state())) {
            transition(id, row.state(), next, actor, null);
        }
    }

    @Override
    public void addOutcome(UUID id, UUID decision, IssueChange.Outcome outcome) {
        jdbc.sql("""
                insert into casework.outcomes (issue_id, decision_id, result, summary, applicability, limitations)
                values (:id, :decision, :result, :summary, :applicability, :limitations)
                """).param("id", id).param("decision", decision).param("result", outcome.result())
                .param("summary", outcome.summary()).param("applicability", outcome.applicability())
                .param("limitations", outcome.limitations()).update();
    }

    @Override
    public Optional<PublishedSource> publishedSource(UUID organization, IssueChange.Reference reference) {
        return publishedSource(organization, reference, true);
    }

    @Override
    public Optional<PublishedSource> readablePublishedSource(UUID organization, IssueChange.Reference reference) {
        return publishedSource(organization, reference, false);
    }

    private Optional<PublishedSource> publishedSource(UUID organization, IssueChange.Reference reference, boolean lock) {
        var sql = reference.document() != null ? """
                select d.id, 'DOCUMENT', p.effective_policy_hash from intake.document_versions v
                  join intake.documents d on d.id = v.document_id and d.published_version_id = v.id
                  join iam.resource_policies p on p.resource_id = d.id
                 where v.id = :version and p.organization_id = :org and v.publish_state = 'PUBLISHED'
                   and d.disposed_at is null
                """ : """
                select v.id, 'KNOWLEDGE_VERSION', p.effective_policy_hash from knowledge.knowledge_versions v
                  join iam.resource_policies p on p.resource_id = v.id
                 where v.id = :version and p.organization_id = :org and v.state = 'PUBLISHED'
                   and (v.effective_from is null or v.effective_from <= now())
                   and (v.expires_at is null or v.expires_at > now())
                """;
        if (lock) sql += reference.document() != null ? " for share of d, v, p" : " for share of v, p";
        return jdbc.sql(sql).param("org", organization)
                .param("version", reference.document() == null ? reference.knowledge() : reference.document())
                .query((row, index) -> new PublishedSource(row.getObject(1, UUID.class), row.getString(2),
                        row.getBytes(3))).optional();
    }

    @Override
    public void recordReference(UUID id, UUID actor, UUID decision, IssueChange.Reference reference,
                                PublishedSource source) {
        jdbc.sql("""
                insert into casework.issue_references (issue_id, reference_type, document_version_id, knowledge_version_id,
                    selection_origin, usage_type, reason, added_by, policy_hash_at_use)
                values (:id, :type, :document, :knowledge, 'USER_SELECTED', 'APPLIED', :reason, :actor, :hash)
                on conflict do nothing
                """).param("id", id).param("type", reference.document() == null ? "KNOWLEDGE_VERSION" : "DOCUMENT_VERSION")
                .param("document", reference.document()).param("knowledge", reference.knowledge())
                .param("reason", reference.reason()).param("actor", actor).param("hash", source.policyHash()).update();
        if (reference.knowledge() != null) {
            jdbc.sql("""
                    insert into knowledge.knowledge_reuse (knowledge_version_id, target_issue_id, target_decision_id,
                        use_type, reason, recorded_by, idempotency_key)
                    values (:knowledge, :id, :decision, 'APPLIED', :reason, :actor, :key)
                    """).param("knowledge", reference.knowledge()).param("id", id).param("decision", decision)
                    .param("reason", reference.reason()).param("actor", actor).param("key", id + "/close").update();
        }
    }

    @Override
    public void close(UUID id, LockedIssue row, UUID actor, UUID decision, String type, String note, boolean knowledge) {
        jdbc.sql("""
                update casework.issues set state = 'CLOSED', closed_reason = 'COMPLETED',
                    close_type = :type, close_note = :note, current_decision_id = :decision, row_version = row_version + 1,
                    knowledge_requested = :knowledge,
                    knowledge_requested_by = case when :knowledge then coalesce(knowledge_requested_by, cast(:actor as uuid)) end,
                    knowledge_requested_at = case when :knowledge then coalesce(knowledge_requested_at, now()) end
                 where id = :id and row_version = :version
                """).param("id", id).param("type", type).param("note", note).param("decision", decision)
                .param("knowledge", knowledge).param("actor", actor).param("version", row.version()).update();
        transition(id, row.state(), "CLOSED", actor, note);
    }

    private void transition(UUID id, String from, String to, UUID actor, String reason) {
        jdbc.sql("""
                insert into casework.issue_state_transitions (issue_id, from_state, to_state, actor_id, reason)
                values (:id, :from, :to, :actor, :reason)
                """).param("id", id).param("from", from).param("to", to)
                .param("actor", actor).param("reason", reason).update();
    }
}
