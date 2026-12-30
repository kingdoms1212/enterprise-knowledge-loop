// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.common.acl.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.common.acl.AclPolicy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PolicyRegistrationDaoImpl extends BaseDao<AclPolicy> implements PolicyRegistrationDao {
    private final JdbcClient jdbc;

    PolicyRegistrationDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.resource_policies", AclPolicy.class).secured("resource_id").id("resource_id"));
        this.jdbc = jdbc;
    }

    @Override
    public boolean activeDepartment(UUID organizationId, UUID departmentId) {
        return jdbc.sql("""
                select id from iam.departments where id = :department and organization_id = :org
                  and active and valid_from <= now() and (valid_to is null or valid_to > now())
                for share
                """).param("org", organizationId).param("department", departmentId).query(UUID.class)
                .optional().isPresent();
    }

    @Override
    public boolean denyEnabled(UUID organizationId) {
        return jdbc.sql("""
                select deny_rules_enabled from iam.policy_settings where organization_id = :org for share
                """).param("org", organizationId).query(Boolean.class).optional().orElse(false);
    }

    @Override
    public Optional<UUID> departmentPrincipal(UUID organizationId, UUID departmentId) {
        return jdbc.sql("""
                select id from iam.principals where organization_id = :org and kind = 'DEPARTMENT'
                 and department_id = :dept
                """).param("org", organizationId).param("dept", departmentId).query(UUID.class).optional();
    }

    @Override
    public Optional<Template> template(ResourcePolicyRegistration r) {
        return jdbc.sql("""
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
                .query((row, index) -> new Template(row.getObject(1, UUID.class), row.getLong(2), row.getString(3),
                        row.getString(4), row.getString(5), row.getString(6), row.getBoolean(7), row.getString(8))).optional();
    }

    @Override
    public List<Rule> rules(ResourcePolicyRegistration r, UUID template) {
        return jdbc.sql("""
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
                .query((row, index) -> new Rule(row.getObject(1, UUID.class), row.getString(2), row.getString(3))).list();
    }

    @Override
    public Optional<FolderPolicy> inheritedPolicy(ResourcePolicyRegistration r) {
        return jdbc.sql("""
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
    public List<Rule> currentRules(UUID acl) {
        return jdbc.sql("""
                select principal_id, action, effect from iam.aces
                 where acl_id = :acl and emergency_grant_id is null and valid_from <= now()
                   and (expires_at is null or expires_at > now())
                 order by action, effect, principal_id
                """).param("acl", acl).query((row, index) ->
                        new Rule(row.getObject(1, UUID.class), row.getString(2), row.getString(3))).list();
    }

    @Override
    public UUID acl(ResourcePolicyRegistration r, String canonical, byte[] hash) {
        jdbc.sql("""
                insert into iam.acls (organization_id, canonical_hash, canonical_json, policy_version, created_by)
                values (:org, :hash, cast(:json as jsonb), 1, :actor)
                on conflict (organization_id, canonical_hash) do nothing
                """).param("org", r.organizationId()).param("hash", hash).param("json", canonical)
                .param("actor", r.actorId()).update();
        return jdbc.sql("select id from iam.acls where organization_id = :org and canonical_hash = :hash")
                .param("org", r.organizationId()).param("hash", hash).query(UUID.class).single();
    }

    @Override
    public void insertRule(ResourcePolicyRegistration r, UUID acl, Rule rule) {
        jdbc.sql("""
                insert into iam.aces (acl_id, principal_id, action, effect, valid_from, created_by)
                values (:acl, :principal, :action, :effect, timestamp with time zone '1970-01-01 00:00:00+00', :actor)
                on conflict do nothing
                """).param("acl", acl).param("principal", rule.principal()).param("action", rule.action())
                .param("effect", rule.effect()).param("actor", r.actorId()).update();
    }

    @Override
    public void registerResource(ResourcePolicyRegistration r) {
        jdbc.sql("""
                insert into iam.secured_resources (id, organization_id, resource_type, owner_id)
                values (:id, :org, :type, :actor)
                """).param("id", r.resourceId()).param("org", r.organizationId())
                .param("type", r.resourceType()).param("actor", r.actorId()).update();
    }

    @Override
    public boolean inherit(ResourcePolicyRegistration r) {
        int inserted = jdbc.sql("""
                insert into iam.resource_policies (resource_id, organization_id, owner_department_id, acl_id,
                    classification_level, sharing_scope, parent_resource_id, inherit_acl, department_scope_mode,
                    customer_scope_mode, project_scope_mode, effective_policy_hash, acl_origin)
                select :id, p.organization_id, p.owner_department_id, acl_id, coalesce(:level, classification_level),
                       sharing_scope, resource_id, true, department_scope_mode, customer_scope_mode, project_scope_mode,
                       sha256(convert_to(encode(effective_policy_hash, 'hex') || ':' ||
                             coalesce(cast(:level as text), classification_level::text), 'UTF8')), 'INHERITED'
                  from iam.resource_policies p join intake.document_folders f on f.id = p.resource_id
                 where p.resource_id = :parent and p.organization_id = :org and p.owner_department_id = :dept
                   and f.archived_at is null and not p.blocked and p.classification_level is not null
                   and coalesce(:level, p.classification_level) <= p.classification_level
                """)
                .param("id", r.resourceId()).param("level", r.classification())
                .param("parent", r.parentId()).param("org", r.organizationId()).param("dept", r.departmentId()).update();
        if (inserted == 1) {
            jdbc.sql("""
                    insert into iam.resource_scope_values (resource_id, dimension, department_id, customer_id, project_id)
                    select :id, dimension, department_id, customer_id, project_id
                      from iam.resource_scope_values where resource_id = :parent
                    """).param("id", r.resourceId()).param("parent", r.parentId()).update();
        }
        return inserted == 1;
    }

    @Override
    public void assignTemplate(ResourcePolicyRegistration r, Template t, UUID acl, byte[] hash) {
        jdbc.sql("""
                insert into iam.resource_policies (resource_id, organization_id, owner_department_id, acl_id,
                    classification_level, sharing_scope, inherit_acl, department_scope_mode, customer_scope_mode,
                    project_scope_mode, effective_policy_hash, acl_origin, template_id, template_revision)
                values (:id, :org, :dept, :acl, :level, :sharing, :inherit, :deptMode, :customerMode,
                        :projectMode, :hash, 'TEMPLATE', :template, :revision)
                """).param("id", r.resourceId()).param("org", r.organizationId()).param("dept", r.departmentId())
                .param("acl", acl).param("level", r.classification()).param("sharing", t.sharing())
                .param("inherit", t.inherit()).param("deptMode", t.departmentMode()).param("customerMode", t.customerMode())
                .param("projectMode", t.projectMode()).param("hash", hash).param("template", t.id())
                .param("revision", t.revision()).update();
        if ("RESTRICTED".equals(t.departmentMode())) {
            jdbc.sql("""
                    insert into iam.resource_scope_values (resource_id, dimension, department_id)
                    values (:id, 'DEPARTMENT', :dept)
                    """).param("id", r.resourceId()).param("dept", r.departmentId()).update();
        }
    }
    @Override
    public Optional<TemplatePolicy> lockTemplatePolicy(UUID organizationId, UUID resourceId) {
        return jdbc.sql("""
                select r.resource_type, p.owner_department_id, p.classification_level, p.template_id, p.acl_id, p.acl_origin
                  from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                   and r.organization_id = p.organization_id
                 where p.organization_id = :org and p.resource_id = :id and not p.blocked
                 for update of p
                """).param("org", organizationId).param("id", resourceId)
                .query((row, index) -> new TemplatePolicy(row.getString(1), row.getObject(2, UUID.class),
                        row.getObject(3, Integer.class), row.getObject(4, UUID.class), row.getObject(5, UUID.class),
                        row.getString(6))).optional();
    }

    @Override
    public Optional<Template> templateById(UUID organizationId, UUID templateId) {
        return jdbc.sql("""
                select id, revision, sharing_scope, department_scope_mode, customer_scope_mode,
                       project_scope_mode, inherit_acl, name
                  from iam.policy_templates where organization_id = :org and id = :id for share
                """).param("org", organizationId).param("id", templateId)
                .query((row, index) -> new Template(row.getObject(1, UUID.class), row.getLong(2), row.getString(3),
                        row.getString(4), row.getString(5), row.getString(6), row.getBoolean(7), row.getString(8))).optional();
    }

    @Override
    public void replaceAcl(ResourcePolicyRegistration r, UUID acl, byte[] hash) {
        jdbc.sql("""
                update iam.resource_policies set acl_id = :acl, effective_policy_hash = :hash,
                    policy_revision = policy_revision + 1, row_version = row_version + 1, updated_at = now()
                 where organization_id = :org and resource_id = :id
                """).param("acl", acl).param("hash", hash).param("org", r.organizationId())
                .param("id", r.resourceId()).update();
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type,
                    target_resource_id, decision, reason_code)
                values (:org, :actor, 'POLICY_RECALCULATED', :type, :id, 'ALLOW', 'RELATION_CHANGED')
                """).param("org", r.organizationId()).param("actor", r.actorId()).param("type", r.resourceType())
                .param("id", r.resourceId()).update();
    }

    @Override
    public void moveTemplate(ResourcePolicyRegistration r, Template t, UUID acl, byte[] hash) {
        jdbc.sql("""
                update iam.resource_policies set owner_department_id = :dept, acl_id = :acl, classification_level = :level,
                    sharing_scope = :sharing, inherit_acl = :inherit, department_scope_mode = :deptMode,
                    customer_scope_mode = :customerMode, project_scope_mode = :projectMode, effective_policy_hash = :hash,
                    template_id = :template, template_revision = :revision,
                    policy_revision = policy_revision + 1, row_version = row_version + 1, updated_at = now()
                 where organization_id = :org and resource_id = :id and acl_origin = 'TEMPLATE'
                """).param("id", r.resourceId()).param("org", r.organizationId()).param("dept", r.departmentId())
                .param("acl", acl).param("level", r.classification()).param("sharing", t.sharing())
                .param("inherit", t.inherit()).param("deptMode", t.departmentMode()).param("customerMode", t.customerMode())
                .param("projectMode", t.projectMode()).param("hash", hash).param("template", t.id())
                .param("revision", t.revision()).update();
        jdbc.sql("delete from iam.resource_scope_values where resource_id = :id and dimension = 'DEPARTMENT'")
                .param("id", r.resourceId()).update();
        if ("RESTRICTED".equals(t.departmentMode())) {
            jdbc.sql("""
                    insert into iam.resource_scope_values (resource_id, dimension, department_id)
                    values (:id, 'DEPARTMENT', :dept)
                    """).param("id", r.resourceId()).param("dept", r.departmentId()).update();
        }
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type,
                    target_resource_id, decision, reason_code)
                values (:org, :actor, 'POLICY_REHOMED', :type, :id, 'ALLOW', 'OWNER_DEPARTMENT_CHANGED')
                """).param("org", r.organizationId()).param("actor", r.actorId()).param("type", r.resourceType())
                .param("id", r.resourceId()).update();
    }
}
