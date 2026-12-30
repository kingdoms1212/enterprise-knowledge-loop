// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S091] 2026-12-30 표 소유: 조회만 남긴 QueryDao(정책·ACL 쓰기는 AclDao·AclRuleDao로)
package com.ekl.common.acl.dao;

import com.ekl.common.acl.FolderPolicy;
import com.ekl.common.acl.PolicyRegistrationRule;
import com.ekl.common.acl.PolicyRegistrationTemplate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.framework.dao.QueryDao;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** Reads of policy registration: departments, templates and their rules, the parent folder's policy. */
class PolicyRegistrationDaoImpl extends QueryDao implements PolicyRegistrationDao {
    PolicyRegistrationDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public boolean activeDepartment(UUID organizationId, UUID departmentId) {
        return sql("""
                select id from iam.departments where id = :department and organization_id = :org
                  and active and valid_from <= now() and (valid_to is null or valid_to > now())
                for share
                """).param("org", organizationId).param("department", departmentId).query(UUID.class)
                .optional().isPresent();
    }

    @Override
    public boolean denyEnabled(UUID organizationId) {
        return sql("""
                select deny_rules_enabled from iam.policy_settings where organization_id = :org for share
                """).param("org", organizationId).query(Boolean.class).optional().orElse(false);
    }

    @Override
    public Optional<UUID> departmentPrincipal(UUID organizationId, UUID departmentId) {
        return sql("""
                select id from iam.principals where organization_id = :org and kind = 'DEPARTMENT'
                 and department_id = :dept
                """).param("org", organizationId).param("dept", departmentId).query(UUID.class).optional();
    }

    @Override
    public Optional<PolicyRegistrationTemplate> template(ResourcePolicyRegistration r) {
        return sql("""
                select id, revision, sharing_scope, department_scope_mode, customer_scope_mode,
                       project_scope_mode, inherit_acl, name
                  from iam.policy_templates t
                 where organization_id = :org and resource_type = :type and classification_level = :level
                   and (department_id = :dept or department_id is null) and status = 'ACTIVE'
                   and exists (select 1 from iam.policy_change_requests c
                                where c.id = t.policy_change_id and c.organization_id = t.organization_id
                                  and c.state = 'APPLIED' and c.change_type = 'POLICY_TEMPLATE')
                 order by department_id nulls last limit 1 for share
                """).param("org", r.organizationId()).param("type", r.resourceType())
                .param("level", r.classification()).param("dept", r.departmentId())
                .query((row, index) -> new PolicyRegistrationTemplate(row.getObject(1, UUID.class), row.getLong(2), row.getString(3),
                        row.getString(4), row.getString(5), row.getString(6), row.getBoolean(7), row.getString(8))).optional();
    }

    @Override
    public List<PolicyRegistrationRule> rules(ResourcePolicyRegistration r, UUID template) {
        return sql("""
                with recursive department_path(entrance_id, id) as (
                    select id, id from iam.departments where organization_id = :org and active
                    union
                    select dp.entrance_id, d.id from department_path dp join iam.departments d
                      on d.parent_id = dp.id and d.organization_id = :org and d.active
                ), relation(subject_kind, department_id) as (
                    select 'OWNER_DEPARTMENT', cast(:dept as uuid)
                    union all select 'RECEIVED_DEPARTMENT', cast(:received as uuid)
                    union all select 'PRIMARY_DEPARTMENT', cast(:primary as uuid)
                )
                select distinct p.id, e.action, e.effect
                  from iam.policy_template_entries e
                  left join relation rel on rel.subject_kind = e.subject_kind
                  join iam.principals p on p.organization_id = :org and (
                       (rel.department_id is not null and p.kind = 'DEPARTMENT' and p.department_id = rel.department_id)
                        or (e.subject_kind = 'PRINCIPAL' and p.id = e.principal_id)
                        or (e.subject_kind = 'PRINCIPAL' and e.include_descendants and p.kind = 'DEPARTMENT'
                            and exists (select 1 from iam.principals src
                                        join department_path dp on dp.entrance_id = src.department_id
                                       where src.id = e.principal_id and dp.id = p.department_id))
                        or (rel.department_id is not null and e.include_descendants and p.kind = 'DEPARTMENT'
                            and exists (select 1 from department_path dp
                                        where dp.entrance_id = rel.department_id and dp.id = p.department_id)))
                 where e.template_id = :template
                 order by p.id, e.action, e.effect
                """).param("org", r.organizationId()).param("dept", r.departmentId())
                .param("received", r.receivedDepartmentId()).param("primary", r.primaryDepartmentId())
                .param("template", template)
                .query((row, index) -> new PolicyRegistrationRule(row.getObject(1, UUID.class), row.getString(2), row.getString(3))).list();
    }

    @Override
    public Optional<FolderPolicy> inheritedPolicy(ResourcePolicyRegistration r) {
        return sql("""
                select p.acl_id, f.name, coalesce(:level, p.classification_level), p.sharing_scope
                  from iam.resource_policies p join intake.document_folders f on f.id = p.resource_id
                 where p.resource_id = :parent and p.organization_id = :org and p.owner_department_id = :dept
                   and f.archived_at is null and not p.blocked and p.classification_level is not null
                   and coalesce(:level, p.classification_level) <= p.classification_level
                """).param("level", r.classification()).param("parent", r.parentId()).param("org", r.organizationId())
                .param("dept", r.departmentId()).query((row, index) ->
                        new FolderPolicy(row.getObject(1, UUID.class), row.getString(2), row.getInt(3), row.getString(4))).optional();
    }

    @Override
    public List<PolicyRegistrationRule> currentRules(UUID acl) {
        return sql("""
                select principal_id, action, effect from iam.aces
                 where acl_id = :acl and emergency_grant_id is null and valid_from <= now()
                   and (expires_at is null or expires_at > now())
                 order by action, effect, principal_id
                """).param("acl", acl).query((row, index) ->
                        new PolicyRegistrationRule(row.getObject(1, UUID.class), row.getString(2), row.getString(3))).list();
    }

    @Override
    public Optional<PolicyRegistrationTemplate> templateById(UUID organizationId, UUID templateId) {
        return sql("""
                select id, revision, sharing_scope, department_scope_mode, customer_scope_mode,
                       project_scope_mode, inherit_acl, name
                  from iam.policy_templates where organization_id = :org and id = :id for share
                """).param("org", organizationId).param("id", templateId)
                .query((row, index) -> new PolicyRegistrationTemplate(row.getObject(1, UUID.class), row.getLong(2), row.getString(3),
                        row.getString(4), row.getString(5), row.getString(6), row.getBoolean(7), row.getString(8))).optional();
    }

}
