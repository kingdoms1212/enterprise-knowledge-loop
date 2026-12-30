// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 평가 화면·관문 실행에 쓰는 읽기 전용 QueryDao(쓰기는 EvalSetDao·EvalRunDao)
package com.ekl.core.retrieval.dao;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.framework.dao.QueryDao;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class EvaluationQueryDaoImpl extends QueryDao implements EvaluationQueryDao {
    /**
     * Content the active index serves today: published documents and active knowledge versions that have an active
     * index revision. A candidate pipeline must cover all of it, so nothing searchable disappears after a switch.
     */
    private static final String PUBLISHED = """
            select d.id as resource, d.published_version_id as version, p.policy_revision, 'DOCUMENT' as kind, d.title
              from intake.documents d
              join iam.secured_resources r on r.id = d.id and r.organization_id = :org
              join iam.resource_policies p on p.resource_id = d.id and not p.blocked
             where d.disposed_at is null and d.published_version_id is not null and d.active_index_revision_id is not null
            union all
            select v.id, v.id, p.policy_revision, 'KNOWLEDGE_VERSION', k.title
              from knowledge.knowledge k
              join knowledge.knowledge_versions v on v.id = k.active_version_id and v.state = 'PUBLISHED'
              join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id and not p.blocked
             where k.organization_id = :org and k.active_index_revision_id is not null
            """;

    EvaluationQueryDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<UUID> user(UUID organization, String employeeNo) {
        return sql("""
                select distinct u.id from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                 where u.organization_id = :org and e.employee_no = :no and u.active and u.deactivated_at is null
                """).param("org", organization).param("no", employeeNo).query(UUID.class).optional();
    }

    @Override
    public Map<String, List<UUID>> sourcesByTitle(UUID organization, Collection<String> titles) {
        var found = new LinkedHashMap<String, List<UUID>>();
        sql("select title, array_agg(resource order by resource) from (" + PUBLISHED + """
                ) published where title in (select unnest(cast(:titles as text[]))) group by title
                """).param("org", organization).param("titles", titles.toArray(String[]::new))
                .query((row, i) -> {
                    found.put(row.getString(1), Arrays.asList((UUID[]) row.getArray(2).getArray()));
                    return null;
                }).list();
        return found;
    }

    @Override
    public Optional<Evaluation.SetSummary> set(String task, String split, int version) {
        return sql("""
                select s.id, s.task, s.split, s.version, (select count(*) from eval.eval_items i where i.eval_set_id = s.id)
                  from eval.eval_sets s where s.task = :task and s.split = :split and s.version = :version
                """).param("task", task).param("split", split).param("version", version)
                .query((row, i) -> new Evaluation.SetSummary(row.getObject(1, UUID.class), row.getString(2), row.getString(3),
                        row.getInt(4), row.getInt(5))).optional();
    }

    @Override
    public List<String> groupsInOtherSplit(Collection<String> groups, String split) {
        return sql("""
                select distinct i.group_key from eval.eval_items i join eval.eval_sets s on s.id = i.eval_set_id
                 where s.split <> :split and i.group_key in (select unnest(cast(:groups as text[])))
                """).param("split", split).param("groups", groups.toArray(String[]::new)).query(String.class).list();
    }

    @Override
    public List<Evaluation.FeedbackCandidate> feedbackCandidates(UUID organization) {
        return sql("""
                select f.id, f.rating, f.reason_code, f.reason, f.created_at,
                       coalesce((select e.employee_no from iam.employments e where e.person_id = u.person_id
                                   and e.organization_id = u.organization_id order by e.valid_from desc limit 1), '')
                         || ' ' || u.display_name,
                       r.status, r.outcome_reason, r.retrieval_config,
                       exists (select 1 from eval.eval_item_sources s where s.feedback_id = f.id)
                  from ops.feedback f
                  join ops.rag_requests r on r.id = f.rag_request_id and r.organization_id = :org
                  join iam.users u on u.id = f.author_id
                 where f.target_kind = 'ANSWER'
                 order by f.created_at desc, f.id limit 50
                """).param("org", organization)
                .query((row, i) -> new Evaluation.FeedbackCandidate(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3), row.getString(4), row.getObject(5, OffsetDateTime.class), row.getString(6),
                        row.getString(7), row.getString(8), row.getString(9), row.getBoolean(10))).list();
    }

    @Override
    public Optional<Map.Entry<UUID, Boolean>> answerFeedback(UUID organization, UUID feedback) {
        return sql("""
                select f.author_id, exists (select 1 from eval.eval_item_sources s where s.feedback_id = f.id)
                  from ops.feedback f join ops.rag_requests r on r.id = f.rag_request_id and r.organization_id = :org
                 where f.id = :id and f.target_kind = 'ANSWER'
                """).param("org", organization).param("id", feedback)
                .query((row, i) -> Map.entry(row.getObject(1, UUID.class), row.getBoolean(2))).optional();
    }

    @Override
    public List<Evaluation.SetSummary> sets(UUID organization) {
        // Sets carry no organization; one belongs to the organization whose users its items are asked as.
        return sql("""
                select s.id, s.task, s.split, s.version, count(i.id)
                  from eval.eval_sets s join eval.eval_items i on i.eval_set_id = s.id
                  join iam.users u on u.id = i.access_subject and u.organization_id = :org
                 group by s.id order by s.created_at desc, s.id limit 100
                """).param("org", organization)
                .query((row, i) -> new Evaluation.SetSummary(row.getObject(1, UUID.class), row.getString(2), row.getString(3),
                        row.getInt(4), row.getInt(5))).list();
    }

    @Override
    public List<Evaluation.Item> items(UUID set, UUID organization) {
        return sql("""
                select i.id, i.group_key, i.question, i.access_subject,
                       array(select cast(x as uuid) from jsonb_array_elements_text(i.expected_sources) x),
                       array(select cast(x as uuid) from jsonb_array_elements_text(i.forbidden_sources) x),
                       i.attack_canary, i.expected_type, i.expected_department_id
                  from eval.eval_items i join iam.users u on u.id = i.access_subject and u.organization_id = :org
                 where i.eval_set_id = :set order by i.group_key, i.id
                """).param("set", set).param("org", organization)
                .query((row, i) -> new Evaluation.Item(row.getObject(1, UUID.class), row.getString(2), row.getString(3),
                        row.getObject(4, UUID.class), Arrays.asList((UUID[]) row.getArray(5).getArray()),
                        Arrays.asList((UUID[]) row.getArray(6).getArray()), row.getString(7), row.getString(8),
                        row.getObject(9, UUID.class))).list();
    }

    @Override
    public Optional<SessionContext> subject(UUID organization, UUID user) {
        return sql("""
                select u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                  join iam.assignments a on a.employment_id = e.id and a.organization_id = e.organization_id
                 where u.id = :user and u.organization_id = :org and u.active and u.deactivated_at is null
                   and a.status = 'ACTIVE' and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
                   and e.status = 'ACTIVE' and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                 order by a.id limit 1
                """).param("org", organization).param("user", user)
                .query((rs, i) -> new SessionContext(organization, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), 0L)).optional();
    }

    @Override
    public List<Evaluation.Coverage> coverage(UUID organization) {
        return sql("with published as (" + PUBLISHED + """
                )
                select pv.id, count(distinct pub.resource),
                       count(distinct pub.resource) filter (where i.keyword_state = 'READY'),
                       count(distinct pub.resource) filter (where i.keyword_state = 'READY' and i.vector_state = 'READY')
                  from ops.pipeline_versions pv
                  left join published pub on true
                  left join knowledge.index_revisions i on i.pipeline_version_id = pv.id and i.superseded_at is null
                       and i.policy_revision = pub.policy_revision
                       and ((pub.kind = 'DOCUMENT' and i.document_version_id = pub.version)
                         or (pub.kind = 'KNOWLEDGE_VERSION' and i.version_id = pub.version))
                 where pv.search_backend = 'PGVECTOR_FTS'
                 group by pv.id order by pv.id
                """).param("org", organization)
                .query((row, i) -> new Evaluation.Coverage(row.getObject(1, UUID.class), row.getInt(2), row.getInt(3),
                        row.getInt(4))).list();
    }

    @Override
    public java.util.Map<String, List<UUID>> departmentsByName(UUID organization, java.util.Collection<String> names) {
        if (names.isEmpty()) return java.util.Map.of();
        var found = new java.util.LinkedHashMap<String, List<UUID>>();
        sql("select name, id from iam.departments where organization_id = :org and active and name in (:names)")
                .param("org", organization).param("names", names)
                .query((row, i) -> java.util.Map.entry(row.getString(1), row.getObject(2, UUID.class))).list()
                .forEach(entry -> found.computeIfAbsent(entry.getKey(), key -> new java.util.ArrayList<>()).add(entry.getValue()));
        return found;
    }

    @Override
    public List<com.ekl.core.issue.IssueIntakeJobDepartment> departments(UUID organization, int limit) {
        return sql("select id, name, duty from iam.departments where organization_id = :org and active order by name, id limit :limit")
                .param("org", organization).param("limit", limit)
                .query((row, i) -> new com.ekl.core.issue.IssueIntakeJobDepartment(row.getObject(1, UUID.class),
                        row.getString(2), row.getString(3))).list();
    }

}
