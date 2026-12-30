// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.issue.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IssueCollaboration;
import org.springframework.http.HttpStatus;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
class IssueCollaborationDaoImpl extends BaseDao<IssueCollaborationDaoImpl.TaskRow> implements IssueCollaborationDao {
    /** A department task; its permission is the issue's. */
    record TaskRow(UUID id, UUID issueId, UUID departmentId, String status, long rowVersion) {
    }

    private static final String TASK = """
            select t.id, t.issue_id, t.department_id, d.name, t.task_type, t.required, t.status, t.request_note,
                   t.completion_note, t.due_at, t.assignee_id, t.row_version, history.reason
              from casework.issue_department_tasks t
              join iam.departments d on d.id = t.department_id and d.organization_id = t.organization_id
              left join lateral (select reason from casework.issue_department_task_transitions
                                  where task_id = t.id order by changed_at desc, id desc limit 1) history on true
             where t.organization_id = :org
            """;
    private final JdbcClient jdbc;

    IssueCollaborationDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("casework.issue_department_tasks", TaskRow.class).secured("issue_id"));
        this.jdbc = jdbc;
    }

    @Override
    public List<IssueCollaboration.Task> forIssue(UUID organization, UUID issueId) {
        return jdbc.sql(TASK + """
                 and t.issue_id = :issueId
                 order by (t.status in ('COMPLETED', 'CANCELLED')), t.requested_at desc, t.id desc limit 100
                """).param("org", organization).param("issueId", issueId).query(this::task).list();
    }

    @Override
    public List<IssueCollaboration.Task> received(SessionContext session) {
        return jdbc.sql(TASK + """
                 and t.status <> 'CANCELLED'
                 and t.department_id = (select department_id from iam.assignments
                                      where id = :assignment and organization_id = :org)
                 order by (t.status = 'COMPLETED'), t.requested_at desc, t.id desc limit 100
                """).param("org", session.organizationId()).param("assignment", session.assignmentId())
                .query(this::task).list();
    }

    @Override
    public Optional<IssueCollaboration.Task> find(UUID organization, UUID taskId) {
        return jdbc.sql(TASK + " and t.id = :id").param("org", organization).param("id", taskId)
                .query(this::task).optional();
    }

    @Override
    public Optional<RecordContext> recordContext(UUID organization, UUID issueId) {
        return jdbc.sql("""
                select department_id, state, current_decision_id from casework.issues
                 where id = :issueId and organization_id = :org
                """).param("issueId", issueId).param("org", organization)
                .query((row, i) -> new RecordContext(row.getObject(1, UUID.class), row.getString(2),
                        row.getObject(3, UUID.class))).optional();
    }

    @Override
    public boolean supportsCollaboration(UUID issueId) {
        return jdbc.sql("""
                select count(distinct entry.action) = 2 and count(*) filter (where entry.effect = 'DENY') = 0
                  from iam.resource_policies policy
                  join iam.policy_template_entries entry on entry.template_id = policy.template_id
                 where policy.resource_id = :issueId and policy.acl_origin = 'TEMPLATE'
                   and entry.subject_kind = 'TASK_DEPARTMENTS' and entry.action in ('READ', 'COMMENT')
                """).param("issueId", issueId).query(Boolean.class).single();
    }

    @Override
    public List<IssueCollaboration.Department> targetDepartments(UUID organization, UUID primary) {
        return jdbc.sql("""
                select id, name from iam.departments
                 where organization_id = :org and id <> :primary and active
                   and valid_from <= statement_timestamp() and (valid_to is null or valid_to > statement_timestamp())
                 order by name, id
                """).param("org", organization).param("primary", primary)
                .query((row, i) -> new IssueCollaboration.Department(row.getObject(1, UUID.class), row.getString(2))).list();
    }

    @Override
    public UUID create(SessionContext session, UUID issueId, UUID primary, IssueCollaboration.Request input) {
        return jdbc.sql("""
                insert into casework.issue_department_tasks (organization_id, issue_id, requested_by_department_id,
                    requested_by_user_id, department_id, task_type, required, request_note, due_at)
                values (:org, :issueId, :primary, :actor, :target, :type, :required, :note, :due)
                on conflict (issue_id, department_id, task_type) where status not in ('COMPLETED','CANCELLED')
                    do nothing
                returning id
                """).param("org", session.organizationId()).param("issueId", issueId).param("primary", primary)
                .param("actor", session.accountId()).param("target", input.department()).param("type", input.type())
                .param("required", input.required()).param("note", input.note()).param("due", input.dueAt())
                .query(UUID.class).optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
    }

    @Override
    public void change(IssueCollaboration.Task task, String status, UUID assignee, String completion) {
        int updated = jdbc.sql("""
                update casework.issue_department_tasks set status = :status, assignee_id = :assignee,
                    requested_at = case when :status = 'REQUESTED' then now() else requested_at end,
                    accepted_at = case when :status = 'ACCEPTED' then now()
                                       when :status = 'REQUESTED' then null else accepted_at end,
                    completed_at = case when :status = 'COMPLETED' then now() else null end,
                    returned_to_primary_at = case when :status = 'RETURNED' then now() else null end,
                    completion_note = :completion, row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("status", status).param("assignee", assignee).param("completion", completion)
                .param("id", task.id()).param("version", task.rowVersion()).update();
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @Override
    public void addTransition(UUID task, String from, String to, UUID actor, String reason) {
        jdbc.sql("""
                insert into casework.issue_department_task_transitions (task_id, from_status, to_status, actor_id, reason)
                values (:task, :old, :status, :actor, :reason)
                """).param("task", task).param("old", from).param("status", to).param("actor", actor)
                .param("reason", reason).update();
    }

    @Override
    public UUID addOpinion(IssueCollaboration.Task task, UUID actor, IssueCollaboration.Opinion opinion) {
        var id = jdbc.sql("""
                insert into casework.opinions (issue_id, author_id, department_id, stance, department_task_id)
                values (:issueId, :actor, :department, :stance, :task) returning id
                """).param("issueId", task.issueId()).param("actor", actor).param("department", task.departmentId())
                .param("stance", opinion.stance()).param("task", task.id()).query(UUID.class).single();
        jdbc.sql("""
                insert into casework.opinion_revisions (opinion_id, revision_no, author_id, stance, body)
                values (:id, 1, :actor, :stance, :body)
                """).param("id", id).param("actor", actor).param("stance", opinion.stance())
                .param("body", opinion.body()).update();
        return id;
    }

    @Override
    public UUID addAction(IssueCollaboration.Task task, UUID actor, UUID decision, String description) {
        return jdbc.sql("""
                insert into casework.actions (issue_id, decision_id, assignee_id, description, department_task_id)
                values (:issueId, :decision, :actor, :description, :task) returning id
                """).param("issueId", task.issueId()).param("decision", decision).param("actor", actor)
                .param("description", description).param("task", task.id()).query(UUID.class).single();
    }

    @Override
    public UUID addReference(IssueCollaboration.Task task, UUID actor, IssueCollaboration.Reference reference, byte[] policyHash) {
        return jdbc.sql("""
                insert into casework.issue_references (issue_id, department_task_id, reference_type, document_version_id,
                    knowledge_version_id, selection_origin, usage_type, reason, added_by, policy_hash_at_use)
                values (:issueId, :task, :type, :document, :knowledge, 'USER_SELECTED', :usage, :reason, :actor, :hash)
                on conflict do nothing returning id
                """).param("issueId", task.issueId()).param("task", task.id())
                .param("type", reference.document() == null ? "KNOWLEDGE_VERSION" : "DOCUMENT_VERSION")
                .param("document", reference.document()).param("knowledge", reference.knowledge())
                .param("usage", reference.usage()).param("reason", reference.reason()).param("actor", actor)
                .param("hash", policyHash).query(UUID.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
    }

    @Override
    public List<IssueCollaboration.Entry> entries(UUID task) {
        return jdbc.sql("""
                select o.id, 'OPINION', r.stance, r.body
                  from casework.opinions o join casework.opinion_revisions r
                    on r.opinion_id = o.id and r.revision_no = o.current_revision_no
                 where o.department_task_id = :task
                union all
                select id, 'ACTION', state, description from casework.actions where department_task_id = :task
                order by 2, 1 limit 100
                """).param("task", task).query((row, i) -> new IssueCollaboration.Entry(row.getObject(1, UUID.class),
                        row.getString(2), row.getString(3), row.getString(4))).list();
    }

    @Override
    public List<ReferenceRow> references(UUID task) {
        return jdbc.sql("""
                select id, document_version_id, knowledge_version_id, usage_type, reason
                  from casework.issue_references where department_task_id = :task
                 order by added_at desc, id desc limit 100
                """).param("task", task).query((row, i) -> new ReferenceRow(row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), row.getObject(3, UUID.class), row.getString(4), row.getString(5))).list();
    }

    private IssueCollaboration.Task task(ResultSet row, int index) throws SQLException {
        return new IssueCollaboration.Task(row.getObject("id", UUID.class), row.getObject("issue_id", UUID.class),
                row.getObject("department_id", UUID.class), row.getString("name"), row.getString("task_type"),
                row.getBoolean("required"), row.getString("status"), row.getString("request_note"),
                row.getString("completion_note"), row.getObject("due_at", OffsetDateTime.class),
                row.getObject("assignee_id", UUID.class), row.getLong("row_version"), row.getString("reason"));
    }
}
