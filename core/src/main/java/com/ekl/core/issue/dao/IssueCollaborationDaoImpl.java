// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 부서 협업 과제와 하위 표의 소유 DAO, T를 top-level 레코드로(과제 참조 쓰기는 IssueDao)
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.issue.dao;

import com.ekl.core.issue.RecordContext;
import com.ekl.core.issue.ReferenceRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.IssueDepartmentTask;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** The owner of department tasks with their transitions, opinions and actions; task references go to IssueDao. */
class IssueCollaborationDaoImpl extends BaseDao<IssueDepartmentTask> implements IssueCollaborationDao {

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
        super(jdbc, Table.of("casework.issue_department_tasks", IssueDepartmentTask.class).secured("issue_id")
                .owns("casework.issue_department_task_transitions", "casework.opinions", "casework.opinion_revisions",
                        "casework.actions"));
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
        // [고유 SQL] 조건이 붙은 충돌 처리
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
                .query(UUID.class).optional().orElseThrow(() -> new ConflictException());
    }

    @Override
    public void change(IssueCollaboration.Task task, String status, UUID assignee, String completion) {
        // [고유 SQL] 값이 조건에 따라 달라짐(case)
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
        if (updated != 1) throw new ConflictException();
    }

    @Override
    public void addTransition(UUID task, String from, String to, UUID actor, String reason) {
        owned("casework.issue_department_task_transitions").insert(Values.of()
                .orNull("task_id", task)
                .orNull("from_status", from)
                .orNull("to_status", to)
                .orNull("actor_id", actor)
                .orNull("reason", reason));
    }

    @Override
    public UUID addOpinion(IssueCollaboration.Task task, UUID actor, IssueCollaboration.Opinion opinion) {
        var id = owned("casework.opinions").insertReturning(Values.of()
                .orNull("issue_id", task.issueId())
                .orNull("author_id", actor)
                .orNull("department_id", task.departmentId())
                .orNull("stance", opinion.stance())
                .orNull("department_task_id", task.id()), "id", UUID.class);
        owned("casework.opinion_revisions").insert(Values.of()
                .orNull("opinion_id", id)
                .and("revision_no", 1)
                .orNull("author_id", actor)
                .orNull("stance", opinion.stance())
                .orNull("body", opinion.body()));
        return id;
    }

    @Override
    public UUID addAction(IssueCollaboration.Task task, UUID actor, UUID decision, String description) {
        return owned("casework.actions").insertReturning(Values.of()
                .orNull("issue_id", task.issueId())
                .orNull("decision_id", decision)
                .orNull("assignee_id", actor)
                .orNull("description", description)
                .orNull("department_task_id", task.id()), "id", UUID.class);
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
