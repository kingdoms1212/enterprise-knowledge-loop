// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.knowledge.dao;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeFollowUpDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeFollowUpDao {
    /** Closed in the window, not already a knowledge source, setting off and not part of any candidate yet. */
    private static final String UNCLAIMED_CLOSED = """
            c.state = 'CLOSED' and not c.knowledge_requested
              and exists (select 1 from casework.issue_state_transitions s where s.issue_id = c.id
                           and s.to_state = 'CLOSED' and s.at >= now() - make_interval(days => :days))
              and not exists (select 1 from knowledge.issue_draft_origins o where o.issue_id = c.id)
              and not exists (select 1 from casework.knowledge_candidate_issues kc where kc.issue_id = c.id)
            """;
    private final JdbcClient jdbc;

    KnowledgeFollowUpDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public List<List<UUID>> repeatedWithoutEvidence(int days, int threshold) {
        return jdbc.sql("""
                select array_agg(c.id order by c.id) from casework.issues c
                 where
                """ + UNCLAIMED_CLOSED + """
                   and coalesce(c.close_type, '') <> 'AI_REFERENCE'
                   and not exists (select 1 from casework.issue_references r
                                    where r.issue_id = c.id and r.knowledge_version_id is not null)
                 group by c.organization_id, c.department_id, coalesce(c.type_final, ''), coalesce(c.product_code, '')
                having count(*) >= :threshold
                """).param("days", days).param("threshold", threshold)
                .query((rs, i) -> uuids(rs.getArray(1))).list();
    }

    @Override
    public List<UUID> collaborationWithoutKnowledge(int days) {
        return jdbc.sql("""
                select c.id from casework.issues c
                 where
                """ + UNCLAIMED_CLOSED + """
                   and exists (select 1 from casework.issue_department_tasks t where t.issue_id = c.id
                                and t.status <> 'CANCELLED')
                 order by c.id
                """).param("days", days).query(UUID.class).list();
    }

    @Override
    public void createCandidate(String signal, List<UUID> cases) {
        var id = jdbc.sql("""
                insert into casework.knowledge_candidates (signal, department_id, dedup_key)
                select :signal, department_id, :key from casework.issues where id = :first returning id
                """).param("signal", signal).param("first", cases.getFirst())
                .param("key", signal + ":" + String.join(",", cases.stream().map(UUID::toString).sorted().toList()))
                .query(UUID.class).single();
        for (var issueId : cases) {
            jdbc.sql("insert into casework.knowledge_candidate_issues (candidate_id, issue_id) values (:id, :case)")
                    .param("id", id).param("case", issueId).update();
        }
    }

    @Override
    public List<UUID> improvementTargets(int days, int threshold) {
        return jdbc.sql("""
                select f.knowledge_version_id from ops.feedback f
                  join knowledge.knowledge_versions v on v.id = f.knowledge_version_id and v.state = 'PUBLISHED'
                  join knowledge.knowledge k on k.id = v.knowledge_id and k.active_version_id = v.id
                 where f.rating = 'NEEDS_IMPROVEMENT' and f.created_at >= now() - make_interval(days => :days)
                   and f.created_at > coalesce((select max(c.created_at) from casework.knowledge_candidates c
                                                 where c.knowledge_version_id = v.id), '-infinity'::timestamptz)
                   and not exists (select 1 from knowledge.knowledge_versions o
                                    where o.knowledge_id = k.id and o.state in ('DRAFT','REVIEW'))
                 group by f.knowledge_version_id
                having count(distinct f.author_id) >= :threshold
                 order by f.knowledge_version_id
                """).param("days", days).param("threshold", threshold).query(UUID.class).list();
    }

    @Override
    public void createImprovementCandidate(UUID version) {
        jdbc.sql("""
                insert into casework.knowledge_candidates (signal, department_id, dedup_key, knowledge_version_id)
                select 'IMPROVEMENT_FEEDBACK', p.owner_department_id, 'IMPROVEMENT_FEEDBACK:' || p.resource_id, p.resource_id
                  from iam.resource_policies p where p.resource_id = :version and p.owner_department_id is not null
                on conflict (dedup_key) where status = 'OPEN' do nothing
                """).param("version", version).update();
    }

    @Override
    public Optional<KnowledgeFollowUp.KnowledgeRef> candidateKnowledge(UUID version) {
        return jdbc.sql("""
                select k.id, v.id, k.title, v.version_no,
                       (select count(distinct f.author_id) from ops.feedback f
                         where f.knowledge_version_id = v.id and f.rating = 'NEEDS_IMPROVEMENT'),
                       coalesce((select array_agg(distinct f.reason_code order by f.reason_code) from ops.feedback f
                                  where f.knowledge_version_id = v.id and f.rating = 'NEEDS_IMPROVEMENT'
                                    and f.reason_code is not null), cast('{}' as text[]))
                  from knowledge.knowledge_versions v join knowledge.knowledge k on k.id = v.knowledge_id
                 where v.id = :version
                """).param("version", version).query((rs, i) -> new KnowledgeFollowUp.KnowledgeRef(
                        rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4),
                        rs.getInt(5), Arrays.stream((Object[]) rs.getArray(6).getArray()).map(String::valueOf).toList()))
                .optional();
    }

    @Override
    public void promoteRevision(UUID candidate, long version, UUID revision) {
        jdbc.sql("""
                update casework.knowledge_candidates set status = 'PROMOTED', promoted_version_id = :revision,
                    row_version = row_version + 1 where id = :id and row_version = :version
                """).param("revision", revision).param("id", candidate).param("version", version).update();
    }

    @Override
    public Optional<UUID> assignmentDepartment(UUID organization, UUID assignment) {
        return jdbc.sql("select department_id from iam.assignments where id = :id and organization_id = :org")
                .param("id", assignment).param("org", organization).query(UUID.class).optional();
    }

    @Override
    public List<Row> openCandidates(UUID organization, UUID department) {
        return jdbc.sql("""
                select k.id, k.signal, k.department_id, k.status, k.created_at, k.row_version, k.knowledge_version_id
                  from casework.knowledge_candidates k
                  join iam.departments d on d.id = k.department_id and d.organization_id = :org
                 where k.department_id = :department and k.status = 'OPEN'
                 order by k.created_at desc, k.id limit 50
                """).param("org", organization).param("department", department).query(this::row).list();
    }

    @Override
    public List<KnowledgeFollowUp.IssueRef> candidateIssues(UUID candidate) {
        return jdbc.sql("""
                select c.id, c.title from casework.knowledge_candidate_issues kc join casework.issues c on c.id = kc.issue_id
                 where kc.candidate_id = :id order by c.id
                """).param("id", candidate)
                .query((rs, i) -> new KnowledgeFollowUp.IssueRef(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public Optional<Row> lockCandidate(UUID organization, UUID candidate) {
        return jdbc.sql("""
                select k.id, k.signal, k.department_id, k.status, k.created_at, k.row_version, k.knowledge_version_id
                  from casework.knowledge_candidates k
                  join iam.departments d on d.id = k.department_id and d.organization_id = :org
                 where k.id = :id for update of k
                """).param("org", organization).param("id", candidate).query(this::row).optional();
    }

    @Override
    public void promote(UUID candidate, long version, UUID issueId) {
        jdbc.sql("""
                update casework.knowledge_candidates set status = 'PROMOTED', promoted_issue_id = :case,
                    row_version = row_version + 1 where id = :id and row_version = :version
                """).param("case", issueId).param("id", candidate).param("version", version).update();
    }

    @Override
    public void dismiss(UUID candidate, long version, String reason) {
        jdbc.sql("""
                update casework.knowledge_candidates set status = 'DISMISSED', dismissed_reason = :reason,
                    row_version = row_version + 1 where id = :id and row_version = :version
                """).param("reason", reason).param("id", candidate).param("version", version).update();
    }

    @Override
    public List<KnowledgeFollowUp.ReviewDue> reviewDue(UUID organization, UUID department) {
        return jdbc.sql("""
                select r.knowledge_id, r.knowledge_version_id, r.title, r.version_no, r.review_due_at, v.row_version
                  from knowledge.review_due_items r join knowledge.knowledge_versions v on v.id = r.knowledge_version_id
                 where r.organization_id = :org and r.owner_department_id = :department and r.is_active_version
                 order by r.review_due_at, r.knowledge_version_id limit 50
                """).param("org", organization).param("department", department).query(this::due).list();
    }

    @Override
    public Optional<KnowledgeFollowUp.ReviewDue> lockReviewDue(UUID organization, UUID knowledge, UUID version) {
        return jdbc.sql("""
                select k.id, v.id, k.title, v.version_no, v.review_due_at, v.row_version
                  from knowledge.knowledge_versions v join knowledge.knowledge k on k.id = v.knowledge_id
                 where k.organization_id = :org and k.id = :knowledge and v.id = :version and v.state = 'PUBLISHED'
                   and v.review_due_at is not null
                 for update of v
                """).param("org", organization).param("knowledge", knowledge).param("version", version)
                .query(this::due).optional();
    }

    @Override
    public void completeReview(UUID version, long expected, OffsetDateTime next, UUID actor, UUID organization) {
        jdbc.sql("""
                update knowledge.knowledge_versions set review_due_at = :next, row_version = row_version + 1
                 where id = :id and row_version = :expected
                """).param("next", next).param("id", version).param("expected", expected).update();
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                    decision, reason_code, after_meta)
                values (:org, :actor, 'KNOWLEDGE_REVIEWED', 'KNOWLEDGE_VERSION', :id, 'ALLOW', 'REVIEW_COMPLETED',
                    jsonb_build_object('next_review_at', cast(:next as timestamptz)))
                """).param("org", organization).param("actor", actor).param("id", version).param("next", next).update();
    }

    private Row row(ResultSet rs, int i) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getObject(5, OffsetDateTime.class), rs.getLong(6), rs.getObject(7, UUID.class));
    }

    private KnowledgeFollowUp.ReviewDue due(ResultSet rs, int i) throws SQLException {
        return new KnowledgeFollowUp.ReviewDue(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getInt(4), rs.getObject(5, OffsetDateTime.class), rs.getLong(6));
    }

    private static List<UUID> uuids(Array array) throws SQLException {
        return Arrays.stream((Object[]) array.getArray()).map(value -> (UUID) value).toList();
    }
}
