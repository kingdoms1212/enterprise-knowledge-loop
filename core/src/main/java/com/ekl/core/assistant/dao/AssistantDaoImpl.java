// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 실행·단계·제안 기록
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 도우미 실행·단계·제안 표의 소유 DAO, T를 top-level 레코드로(감사는 AuditDao)
package com.ekl.core.assistant.dao;

import com.ekl.core.assistant.AssistantDepartment;
import com.ekl.core.assistant.StepRow;
import com.ekl.core.assistant.ProposalRow;
import com.ekl.core.assistant.RunRow;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.ekl.core.assistant.AssistantRun;

import com.ekl.framework.session.SessionContext;
import org.springframework.dao.DuplicateKeyException;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AssistantDaoImpl extends BaseDao<AssistantRun> implements AssistantDao {
    private final JdbcClient jdbc;

    AssistantDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.assistant_runs", AssistantRun.class).open().version(null)
                .owns("ops.assistant_steps", "ops.assistant_proposals"));
        this.jdbc = jdbc;
    }

    @Override
    public long policyEpoch(UUID organization) {
        return jdbc.sql("select coalesce(max(revision), 0) from iam.policy_epoch where organization_id = :org")
                .param("org", organization).query(Long.class).single();
    }

    @Override
    public List<AssistantDepartment> departments(UUID organization, int limit) {
        return jdbc.sql("""
                select id, name, duty from iam.departments where organization_id = :org and active
                 order by name, id limit :limit
                """).param("org", organization).param("limit", limit)
                .query((rs, i) -> new AssistantDepartment(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
    }

    @Override
    public void abandonStale(UUID issue, UUID actor, Duration age) {
        // [고유 SQL] 같음이 아닌 조건(목록·범위·부정)
        jdbc.sql("""
                update ops.assistant_runs set state = 'FAILED', stop_reason = 'ABANDONED', finished_at = now()
                 where issue_id = :issue and actor_account_id = :actor and state = 'RUNNING'
                   and started_at < now() - make_interval(secs => :seconds)
                """).param("issue", issue).param("actor", actor).param("seconds", (double) age.toSeconds()).update();
    }

    @Override
    public boolean start(UUID id, SessionContext session, UUID issue, long epoch, long issueVersion, String prompt) {
        try {
            insert(Values.of()
                    .orNull("id", id)
                    .orNull("organization_id", session.organizationId())
                    .orNull("issue_id", issue)
                    .orNull("actor_account_id", session.accountId())
                    .orNull("actor_assignment_id", session.assignmentId())
                    .orNull("policy_epoch", epoch)
                    .orNull("issue_version", issueVersion)
                    .orNull("prompt_version", prompt));
            return true;
        } catch (DuplicateKeyException running) {
            return false;
        }
    }

    @Override
    public void addStep(UUID run, StepRow step) {
        owned("ops.assistant_steps").insert(Values.of()
                .orNull("run_id", run)
                .orNull("step_no", step.step())
                .orNull("kind", step.kind())
                .orNull("tool", step.tool())
                .orNull("argument", step.argument())
                .orNull("outcome", step.outcome())
                .json("results", step.results())
                .orNull("flags", step.flags().toArray(String[]::new))
                .orNull("latency_ms", step.latencyMs()));
    }

    @Override
    public void finish(UUID run, String state, String stopReason, int steps, String model) {
        updateWhere(Values.of("state", state)
                .and("stop_reason", stopReason)
                .and("steps", steps)
                .and("model", model)
                .now("finished_at"), Values.of("id", run)
                .and("state", "RUNNING"));
    }

    @Override
    public void addProposal(UUID id, UUID run, SessionContext session, UUID issue, String kind, String before,
                            String after, String reason, String evidence, long issueVersion) {
        owned("ops.assistant_proposals").insert(Values.of()
                .orNull("id", id)
                .orNull("run_id", run)
                .orNull("organization_id", session.organizationId())
                .orNull("issue_id", issue)
                .orNull("kind", kind)
                .json("before_value", before)
                .json("after_value", after)
                .orNull("reason", reason)
                .json("evidence", evidence)
                .orNull("issue_version", issueVersion));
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
        owned("ops.assistant_proposals").update(Values.of("state", state)
                .and("decided_by", actor)
                .now("decided_at")
                .and("decision_note", note), Values.of("id", id)
                .and("state", "PROPOSED"));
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
