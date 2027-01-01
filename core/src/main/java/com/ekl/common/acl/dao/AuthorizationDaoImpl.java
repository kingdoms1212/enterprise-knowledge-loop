// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S037] 2026-11-30 허용 범위 일괄 계산
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S109] 2027-01-01 참조·부모의 조회용 행(closure·policy_paths)이 있는지 같이 읽음(목록 SQL과 같은 판정)
package com.ekl.common.acl.dao;

import com.ekl.common.acl.AuthorizationDimensionValue;
import com.ekl.common.acl.AuthorizationRule;
import com.ekl.common.acl.AuthorizationSubject;
import com.ekl.common.acl.AuthorizationAce;
import com.ekl.common.acl.AuthorizationPolicy;
import com.ekl.common.acl.AuthorizationDependency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AuthorizationDaoImpl implements AuthorizationDao {
    /** The search lookup row of the current parent exists (the list SQL needs it, AccessConditions.path). */
    private static final String PARENT_INDEXED = """
            (rp.parent_resource_id is null or exists (select 1 from iam.resource_policy_paths pp
                 where pp.resource_id = rp.resource_id and pp.ancestor_resource_id = rp.parent_resource_id))""";
    /** The search lookup row of a dependency exists (the list SQL needs it, AccessConditions.permitted). */
    private static final String INDEXED = """
            exists (select 1 from iam.resource_dependency_closure dc where dc.resource_id = d.resource_id
                     and dc.source_resource_id = d.depends_on_resource_id and dc.action = d.required_action)""";

    private final JdbcClient jdbc;

    AuthorizationDaoImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AuthorizationSubject> loadSubject(SessionContext session) {
        return jdbc.sql("""
                select e.person_id, a.department_id, e.clearance_level
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id and e.organization_id = a.organization_id
                  join iam.departments d on d.id = a.department_id and d.organization_id = a.organization_id
                  join iam.users u on u.id = :accountId and u.person_id = e.person_id
                                   and u.organization_id = e.organization_id
                 where a.id = :assignmentId and a.employment_id = :employmentId and a.organization_id = :orgId
                   and u.active and u.deactivated_at is null
                   and a.status = 'ACTIVE' and a.valid_from <= statement_timestamp() and (a.valid_to is null or a.valid_to > statement_timestamp())
                   and e.status = 'ACTIVE' and e.valid_from <= statement_timestamp() and (e.valid_to is null or e.valid_to > statement_timestamp())
                   and d.active and d.valid_from <= statement_timestamp() and (d.valid_to is null or d.valid_to > statement_timestamp())
                """)
                .param("assignmentId", session.assignmentId()).param("employmentId", session.employmentId())
                .param("orgId", session.organizationId()).param("accountId", session.accountId())
                .query((row, index) -> new AuthorizationSubject(row.getObject("person_id", UUID.class),
                        row.getObject("department_id", UUID.class), row.getObject("clearance_level", Integer.class)))
                .optional();
    }

    @Override
    public List<UUID> loadPrincipals(SessionContext session, AuthorizationSubject subject) {
        return jdbc.sql("""
                select p.id
                  from iam.principals p
                 where p.organization_id = :orgId
                   and (p.kind = 'EVERYONE'
                        or (p.kind = 'USER' and p.person_id = :personId)
                        or (p.kind = 'DEPARTMENT' and p.department_id = :departmentId)
                        or (p.kind = 'GROUP' and exists (
                            select 1 from iam.group_memberships m
                             where m.assignment_id = :assignmentId and m.organization_id = p.organization_id
                               and m.group_id = p.group_id and m.valid_from <= statement_timestamp()
                               and (m.valid_to is null or m.valid_to > statement_timestamp())))
                        or (p.kind = 'ROLE' and exists (
                            select 1 from iam.role_bindings rb
                             where rb.assignment_id = :assignmentId and rb.role_id = p.role_id
                               and rb.status = 'ACTIVE' and rb.valid_from <= statement_timestamp()
                               and (rb.valid_to is null or rb.valid_to > statement_timestamp()))))
                """)
                .param("orgId", session.organizationId()).param("personId", subject.personId())
                .param("departmentId", subject.departmentId()).param("assignmentId", session.assignmentId())
                .query(UUID.class).list();
    }

    @Override
    public List<String> loadActions(UUID assignmentId) {
        return jdbc.sql("""
                select distinct rp.permission_code
                  from iam.role_bindings rb
                  join iam.role_permissions rp on rp.role_id = rb.role_id
                 where rb.assignment_id = :assignmentId and rb.status = 'ACTIVE' and rb.valid_from <= statement_timestamp()
                   and (rb.valid_to is null or rb.valid_to > statement_timestamp())
                """).param("assignmentId", assignmentId).query(String.class).list();
    }

    @Override
    public List<AuthorizationDimensionValue> loadSubjectScopes(SessionContext session) {
        return jdbc.sql("""
                select dimension, coalesce(department_id, customer_id, project_id) as value_id
                  from iam.assignment_scope_grants
                 where assignment_id = :assignmentId and organization_id = :orgId and status = 'ACTIVE'
                   and valid_from <= statement_timestamp() and (valid_to is null or valid_to > statement_timestamp())
                """).param("assignmentId", session.assignmentId()).param("orgId", session.organizationId())
                .query((row, index) -> new AuthorizationDimensionValue(row.getString("dimension"),
                        row.getObject("value_id", UUID.class))).list();
    }

    @Override
    public Optional<AuthorizationPolicy> loadPolicy(UUID organizationId, UUID resourceId) {
        return jdbc.sql("""
                select rp.resource_id, rp.acl_id, rp.policy_revision, rp.classification_level, rp.blocked,
                       rp.parent_resource_id, sr.resource_type, rp.department_scope_mode, rp.customer_scope_mode,
                       rp.project_scope_mode, %s as parent_indexed
                  from iam.resource_policies rp
                  join iam.secured_resources sr on sr.id = rp.resource_id and sr.organization_id = rp.organization_id
                  join iam.acls acl on acl.id = rp.acl_id and acl.organization_id = rp.organization_id
                 where rp.organization_id = :orgId and rp.resource_id = :resourceId
                   and not exists (select 1 from intake.documents d
                                    where d.id = sr.id and d.disposed_at is not null)
                   and not exists (select 1 from intake.document_folders f
                                    where f.id = sr.id and f.archived_at is not null)
                """.formatted(PARENT_INDEXED)).param("orgId", organizationId).param("resourceId", resourceId)
                .query((row, index) -> new AuthorizationPolicy(row.getObject("resource_id", UUID.class),
                        row.getObject("acl_id", UUID.class), row.getLong("policy_revision"),
                        row.getObject("classification_level", Integer.class), row.getBoolean("blocked"),
                        row.getObject("parent_resource_id", UUID.class), row.getString("resource_type"),
                        row.getString("department_scope_mode"), row.getString("customer_scope_mode"),
                        row.getString("project_scope_mode"), row.getBoolean("parent_indexed"))).optional();
    }

    @Override
    public List<AuthorizationRule> loadRules(UUID organizationId, UUID aclId, String action) {
        return jdbc.sql("""
                select a.principal_id, a.effect, a.emergency_grant_id, eg.resource_id, eg.requester_id
                  from iam.aces a
                  join iam.principals p on p.id = a.principal_id and p.organization_id = :orgId
                  left join iam.emergency_access_grants eg on eg.id = a.emergency_grant_id
                       and eg.organization_id = :orgId and eg.state = 'APPROVED'
                       and eg.valid_from <= statement_timestamp() and eg.expires_at > statement_timestamp()
                 where a.acl_id = :aclId and a.action = :action and a.valid_from <= statement_timestamp()
                   and (a.expires_at is null or a.expires_at > statement_timestamp())
                """).param("orgId", organizationId).param("aclId", aclId).param("action", action)
                .query((row, index) -> new AuthorizationRule(row.getObject("principal_id", UUID.class), row.getString("effect"),
                        row.getObject("emergency_grant_id", UUID.class), row.getObject("resource_id", UUID.class),
                        row.getObject("requester_id", UUID.class))).list();
    }

    @Override
    public List<AuthorizationDimensionValue> loadPolicyScopes(UUID resourceId) {
        return jdbc.sql("""
                select dimension, coalesce(department_id, customer_id, project_id) as value_id
                  from iam.resource_scope_values where resource_id = :resourceId
                """).param("resourceId", resourceId)
                .query((row, index) -> new AuthorizationDimensionValue(row.getString("dimension"),
                        row.getObject("value_id", UUID.class))).list();
    }

    @Override
    public boolean hasTaskGrant(UUID organization, UUID caseId, UUID taskId, UUID department, String action) {
        return jdbc.sql("""
                select exists (
                    select 1 from casework.issue_department_tasks task
                    join iam.resource_policies policy on policy.resource_id = task.issue_id
                        and policy.organization_id = task.organization_id
                    join iam.policy_template_entries entry on entry.template_id = policy.template_id
                    where task.id = :task and task.issue_id = :caseId and task.organization_id = :org
                      and task.department_id = :department and task.status <> 'CANCELLED'
                      and policy.acl_origin = 'TEMPLATE' and entry.subject_kind = 'TASK_DEPARTMENTS'
                      and entry.action = :action and entry.effect = 'ALLOW'
                      and not exists (select 1 from iam.policy_template_entries denied
                          where denied.template_id = entry.template_id and denied.subject_kind = 'TASK_DEPARTMENTS'
                            and denied.action = entry.action and denied.effect = 'DENY'))
                """).param("org", organization).param("caseId", caseId).param("task", taskId)
                .param("department", department).param("action", action).query(Boolean.class).single();
    }

    @Override
    public List<AuthorizationDependency> loadDependencies(UUID resourceId) {
        return jdbc.sql("""
                select d.depends_on_resource_id, d.required_action, %s as indexed
                  from iam.resource_dependencies d
                 where d.resource_id = :resourceId and d.released_by_review_id is null
                """.formatted(INDEXED)).param("resourceId", resourceId)
                .query((row, index) -> new AuthorizationDependency(row.getObject("depends_on_resource_id", UUID.class),
                        row.getString("required_action"), row.getBoolean("indexed"))).list();
    }

    @Override
    public java.util.Map<UUID, AuthorizationPolicy> loadPolicies(UUID organizationId, List<UUID> resourceIds) {
        var result = new java.util.HashMap<UUID, AuthorizationPolicy>();
        for (var chunk : chunks(resourceIds)) {
            jdbc.sql("""
                    select rp.resource_id, rp.acl_id, rp.policy_revision, rp.classification_level, rp.blocked,
                           rp.parent_resource_id, sr.resource_type, rp.department_scope_mode, rp.customer_scope_mode,
                           rp.project_scope_mode, %s as parent_indexed
                      from iam.resource_policies rp
                      join iam.secured_resources sr on sr.id = rp.resource_id and sr.organization_id = rp.organization_id
                      join iam.acls acl on acl.id = rp.acl_id and acl.organization_id = rp.organization_id
                     where rp.organization_id = :orgId and rp.resource_id in (:ids)
                       and not exists (select 1 from intake.documents d
                                        where d.id = sr.id and d.disposed_at is not null)
                       and not exists (select 1 from intake.document_folders f
                                        where f.id = sr.id and f.archived_at is not null)
                    """.formatted(PARENT_INDEXED)).param("orgId", organizationId).param("ids", chunk)
                    .query((row, index) -> new AuthorizationPolicy(row.getObject("resource_id", UUID.class),
                            row.getObject("acl_id", UUID.class), row.getLong("policy_revision"),
                            row.getObject("classification_level", Integer.class), row.getBoolean("blocked"),
                            row.getObject("parent_resource_id", UUID.class), row.getString("resource_type"),
                            row.getString("department_scope_mode"), row.getString("customer_scope_mode"),
                            row.getString("project_scope_mode"), row.getBoolean("parent_indexed"))).list()
                    .forEach(policy -> result.put(policy.resourceId(), policy));
        }
        return result;
    }

    @Override
    public java.util.Map<String, List<AuthorizationRule>> loadRulesFor(UUID organizationId, List<UUID> aclIds, List<String> actions) {
        var result = new java.util.HashMap<String, List<AuthorizationRule>>();
        for (var chunk : chunks(aclIds)) {
            jdbc.sql("""
                    select a.acl_id, a.action, a.principal_id, a.effect, a.emergency_grant_id, eg.resource_id, eg.requester_id
                      from iam.aces a
                      join iam.principals p on p.id = a.principal_id and p.organization_id = :orgId
                      left join iam.emergency_access_grants eg on eg.id = a.emergency_grant_id
                           and eg.organization_id = :orgId and eg.state = 'APPROVED'
                           and eg.valid_from <= statement_timestamp() and eg.expires_at > statement_timestamp()
                     where a.acl_id in (:acls) and a.action in (:actions) and a.valid_from <= statement_timestamp()
                       and (a.expires_at is null or a.expires_at > statement_timestamp())
                    """).param("orgId", organizationId).param("acls", chunk).param("actions", actions)
                    .query((row, index) -> java.util.Map.entry(row.getObject("acl_id", UUID.class) + "|" + row.getString("action"),
                            new AuthorizationRule(row.getObject("principal_id", UUID.class), row.getString("effect"),
                                    row.getObject("emergency_grant_id", UUID.class), row.getObject("resource_id", UUID.class),
                                    row.getObject("requester_id", UUID.class)))).list()
                    .forEach(entry -> result.computeIfAbsent(entry.getKey(), key -> new java.util.ArrayList<>()).add(entry.getValue()));
        }
        return result;
    }

    @Override
    public java.util.Map<UUID, List<AuthorizationDimensionValue>> loadPolicyScopesFor(List<UUID> resourceIds) {
        var result = new java.util.HashMap<UUID, List<AuthorizationDimensionValue>>();
        for (var chunk : chunks(resourceIds)) {
            jdbc.sql("""
                    select resource_id, dimension, coalesce(department_id, customer_id, project_id) as value_id
                      from iam.resource_scope_values where resource_id in (:ids)
                    """).param("ids", chunk)
                    .query((row, index) -> java.util.Map.entry(row.getObject("resource_id", UUID.class),
                            new AuthorizationDimensionValue(row.getString("dimension"), row.getObject("value_id", UUID.class)))).list()
                    .forEach(entry -> result.computeIfAbsent(entry.getKey(), key -> new java.util.ArrayList<>()).add(entry.getValue()));
        }
        return result;
    }

    @Override
    public java.util.Map<UUID, List<AuthorizationDependency>> loadDependenciesFor(List<UUID> resourceIds) {
        var result = new java.util.HashMap<UUID, List<AuthorizationDependency>>();
        for (var chunk : chunks(resourceIds)) {
            jdbc.sql("""
                    select d.resource_id, d.depends_on_resource_id, d.required_action, %s as indexed
                      from iam.resource_dependencies d
                     where d.resource_id in (:ids) and d.released_by_review_id is null
                    """.formatted(INDEXED)).param("ids", chunk)
                    .query((row, index) -> java.util.Map.entry(row.getObject("resource_id", UUID.class),
                            new AuthorizationDependency(row.getObject("depends_on_resource_id", UUID.class),
                                    row.getString("required_action"), row.getBoolean("indexed")))).list()
                    .forEach(entry -> result.computeIfAbsent(entry.getKey(), key -> new java.util.ArrayList<>()).add(entry.getValue()));
        }
        return result;
    }

    @Override
    public List<AuthorizationAce> loadAces(UUID organizationId, java.util.Collection<UUID> principals,
                              java.util.Collection<String> actions) {
        if (principals.isEmpty() || actions.isEmpty()) return List.of();
        return jdbc.sql("""
                select distinct a.acl_id, a.action, a.effect, a.emergency_grant_id
                  from iam.aces a
                  join iam.principals p on p.id = a.principal_id and p.organization_id = :orgId
                 where a.principal_id in (:principals) and a.action in (:actions)
                   and a.valid_from <= statement_timestamp()
                   and (a.expires_at is null or a.expires_at > statement_timestamp())
                """).param("orgId", organizationId).param("principals", List.copyOf(principals))
                .param("actions", List.copyOf(actions))
                .query((row, index) -> new AuthorizationAce(row.getObject("acl_id", UUID.class), row.getString("action"),
                        row.getString("effect"), row.getObject("emergency_grant_id", UUID.class))).list();
    }

    @Override
    public long loadEpoch(UUID organizationId) {
        return jdbc.sql("select revision from iam.policy_epoch where organization_id = :orgId")
                .param("orgId", organizationId).query(Long.class).optional().orElse(0L);
    }

    private static <T> List<List<T>> chunks(List<T> values) {
        var result = new java.util.ArrayList<List<T>>();
        for (int i = 0; i < values.size(); i += 1000) {
            result.add(values.subList(i, Math.min(values.size(), i + 1000)));
        }
        return result;
    }
}
