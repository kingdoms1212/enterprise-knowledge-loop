// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 실행·단계·제안 기록
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.assistant.dao;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import org.springframework.dao.DuplicateKeyException;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AssistantDaoImpl extends BaseDao<AssistantDaoImpl.RunTable> implements AssistantDao {
    /** One assistant run; only its starter sees it, so READ does not filter it. */
    record RunTable(UUID id, UUID organizationId, UUID issueId, UUID actorAccountId, String state, int steps) {
    }
    private final JdbcClient jdbc;

    AssistantDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.assistant_runs", RunTable.class).open().version(null));
        this.jdbc = jdbc;
    }

    @Override
    public long policyEpoch(UUID organization) {
        return jdbc.sql("select coalesce(max(revision), 0) from iam.policy_epoch where organization_id = :org")
                .param("org", organization).query(Long.class).single();
    }

    @Override
    public List<Department> departments(UUID organization, int limit) {
        return jdbc.sql("""
                select id, name, duty from iam.departments where organization_id = :org and active
                 order by name, id limit :limit
                """).param("org", organization).param("limit", limit)
                .query((rs, i) -> new Department(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
    }

    @Override
    public void abandonStale(UUID issue, UUID actor, Duration age) {
        jdbc.sql("""
                update ops.assistant_runs set state = 'FAILED', stop_reason = 'ABANDONED', finished_at = now()
                 where issue_id = :issue and actor_account_id = :actor and state = 'RUNNING'
                   and started_at < now() - make_interval(secs => :seconds)
                """).param("issue", issue).param("actor", actor).param("seconds", (double) age.toSeconds()).update();
    }

    @Override
    public boolean start(UUID id, SessionContext session, UUID issue, long epoch, long issueVersion, String prompt) {
        try {
            jdbc.sql("""
                    insert into ops.assistant_runs (id, organization_id, issue_id, actor_account_id, actor_assignment_id,
                        policy_epoch, issue_version, prompt_version)
                    values (:id, :org, :issue, :actor, :assignment, :epoch, :version, :prompt)
                    """).param("id", id).param("org", session.organizationId()).param("issue", issue)
                    .param("actor", session.accountId()).param("assignment", session.assignmentId())
                    .param("epoch", epoch).param("version", issueVersion).param("prompt", prompt).update();
            return true;
        } catch (DuplicateKeyException running) {
            return false;
        }
    }

    @Override
    public void addStep(UUID run, StepRow step) {
        jdbc.sql("""
                insert into ops.assistant_steps (run_id, step_no, kind, tool, argument, outcome, results, flags, latency_ms)
                values (:run, :step, :kind, :tool, :argument, :outcome, cast(:results as jsonb), :flags, :latency)
                """).param("run", run).param("step", step.step()).param("kind", step.kind()).param("tool", step.tool())
                .param("argument", step.argument()).param("outcome", step.outcome()).param("results", step.results())
                .param("flags", step.flags().toArray(String[]::new)).param("latency", step.latencyMs()).update();
    }

    @Override
    public void finish(UUID run, String state, String stopReason, int steps, String model) {
        jdbc.sql("""
                update ops.assistant_runs set state = :state, stop_reason = :reason, steps = :steps, model = :model,
                       finished_at = now()
                 where id = :run and state = 'RUNNING'
                """).param("run", run).param("state", state).param("reason", stopReason).param("steps", steps)
                .param("model", model).update();
    }

    @Override
    public void addProposal(UUID id, UUID run, SessionContext session, UUID issue, String kind, String before,
                            String after, String reason, String evidence, long issueVersion) {
        jdbc.sql("""
                insert into ops.assistant_proposals (id, run_id, organization_id, issue_id, kind, before_value,
                    after_value, reason, evidence, issue_version)
                values (:id, :run, :org, :issue, :kind, cast(:before as jsonb), cast(:after as jsonb), :reason,
                    cast(:evidence as jsonb), :version)
                """).param("id", id).param("run", run).param("org", session.organizationId()).param("issue", issue)
                .param("kind", kind).param("before", before).param("after", after).param("reason", reason)
                .param("evidence", evidence).param("version", issueVersion).update();
    }

    @Override
    public List<RunRow> runs(UUID issue, UUID actor, int limit) {
        return jdbc.sql("""
                select id, state, stop_reason, steps, model, prompt_version, started_at, finished_at
                  from ops.assistant_runs where issue_id = :issue and actor_account_id = :actor
                 order by started_at desc, id desc limit :limit
                """).param("issue", issue).param("actor", actor).param("limit", limit)
                .query((rs, i) -> new RunRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getString(5), rs.getString(6), rs.getObject(7, OffsetDateTime.class),
                        rs.getObject(8, OffsetDateTime.class))).list();
    }

    @Override
    public List<StepRow> steps(UUID run) {
        return jdbc.sql("""
                select step_no, kind, tool, argument, outcome, results::text, flags, latency_ms
                  from ops.assistant_steps where run_id = :run order by step_no
                """).param("run", run)
                .query((rs, i) -> new StepRow(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), strings(rs.getArray(7)), rs.getInt(8))).list();
    }

    @Override
    public Optional<ProposalRow> proposalOfRun(UUID run) {
        return jdbc.sql(PROPOSAL + " where p.run_id = :run").param("run", run).query(this::proposal).optional();
    }

    @Override
    public Optional<ProposalRow> lockProposal(UUID organization, UUID id) {
        return jdbc.sql(PROPOSAL + " where p.id = :id and p.organization_id = :org for update of p")
                .param("id", id).param("org", organization).query(this::proposal).optional();
    }

    @Override
    public void decide(UUID id, String state, UUID actor, String note) {
        jdbc.sql("""
                update ops.assistant_proposals set state = :state, decided_by = :actor, decided_at = now(),
                       decision_note = :note
                 where id = :id and state = 'PROPOSED'
                """).param("id", id).param("state", state).param("actor", actor).param("note", note).update();
    }

    @Override
    public void audit(SessionContext session, String action, String targetType, UUID target, String reason,
                      String before, String after) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, actor_assignment_id, context_revision, action,
                    target_type, target_resource_id, decision, reason_code, before_meta, after_meta)
                values (:org, :actor, :assignment, :revision, :action, :type, :target, 'ALLOW', :reason,
                    cast(:before as jsonb), cast(:after as jsonb))
                """).param("org", session.organizationId()).param("actor", session.accountId())
                .param("assignment", session.assignmentId()).param("revision", session.contextRevision())
                .param("action", action).param("type", targetType).param("target", target).param("reason", reason)
                .param("before", before).param("after", after).update();
    }

    private static final String PROPOSAL = """
            select p.id, p.run_id, p.issue_id, r.actor_account_id, p.kind, p.before_value::text, p.after_value::text,
                   p.reason, p.evidence::text, p.issue_version, p.state, p.decision_note
              from ops.assistant_proposals p join ops.assistant_runs r on r.id = p.run_id
            """;

    private ProposalRow proposal(ResultSet rs, int row) throws SQLException {
        return new ProposalRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                rs.getString(9), rs.getLong(10), rs.getString(11), rs.getString(12));
    }

    private static List<String> strings(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }
}
