// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: 정책 등록·변경·긴급 접근·부서 승계·폴더에 나뉘어 있던 정책 쓰기와 잠금을 모음
package com.ekl.common.acl.dao;

import com.ekl.common.acl.TemplatePolicy;
import com.ekl.common.acl.PolicyRegistrationTemplate;
import com.ekl.common.acl.EmergencyAccessTarget;
import com.ekl.common.acl.AclResource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.AclPolicy;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AclDaoImpl extends BaseDao<AclPolicy> implements AclDao {
    private final JdbcClient jdbc;

    AclDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.resource_policies", AclPolicy.class).secured("resource_id").id("resource_id")
                .owns("iam.resource_scope_values", "iam.secured_resources"));
        this.jdbc = jdbc;
    }

    @Override
    public void registerResource(ResourcePolicyRegistration r) {
        owned("iam.secured_resources").insert(Values.of()
                .orNull("id", r.resourceId())
                .orNull("organization_id", r.organizationId())
                .orNull("resource_type", r.resourceType())
                .orNull("owner_id", r.actorId()));
    }

    @Override
    public boolean inherit(ResourcePolicyRegistration r) {
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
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
            // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
            jdbc.sql("""
                    insert into iam.resource_scope_values (resource_id, dimension, department_id, customer_id, project_id)
                    select :id, dimension, department_id, customer_id, project_id
                      from iam.resource_scope_values where resource_id = :parent
                    """).param("id", r.resourceId()).param("parent", r.parentId()).update();
        }
        return inserted == 1;
    }

    @Override
    public void assignTemplate(ResourcePolicyRegistration r, PolicyRegistrationTemplate t, UUID acl, byte[] hash) {
        insert(Values.of()
                .orNull("resource_id", r.resourceId())
                .orNull("organization_id", r.organizationId())
                .orNull("owner_department_id", r.departmentId())
                .orNull("acl_id", acl)
                .orNull("classification_level", r.classification())
                .orNull("sharing_scope", t.sharing())
                .orNull("inherit_acl", t.inherit())
                .orNull("department_scope_mode", t.departmentMode())
                .orNull("customer_scope_mode", t.customerMode())
                .orNull("project_scope_mode", t.projectMode())
                .orNull("effective_policy_hash", hash)
                .and("acl_origin", "TEMPLATE")
                .orNull("template_id", t.id())
                .orNull("template_revision", t.revision()));
        if ("RESTRICTED".equals(t.departmentMode())) {
            owned("iam.resource_scope_values").insert(Values.of()
                    .orNull("resource_id", r.resourceId())
                    .and("dimension", "DEPARTMENT")
                    .orNull("department_id", r.departmentId()));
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
    public void replaceAcl(ResourcePolicyRegistration r, UUID acl, byte[] hash) {
        updateWhere(Values.of("acl_id", acl)
                .and("effective_policy_hash", hash)
                .increment("policy_revision")
                .increment("row_version")
                .now("updated_at"), Values.of("organization_id", r.organizationId())
                .and("resource_id", r.resourceId()));
    }

    @Override
    public void moveTemplate(ResourcePolicyRegistration r, PolicyRegistrationTemplate t, UUID acl, byte[] hash) {
        updateWhere(Values.of("owner_department_id", r.departmentId())
                .and("acl_id", acl)
                .and("classification_level", r.classification())
                .and("sharing_scope", t.sharing())
                .and("inherit_acl", t.inherit())
                .and("department_scope_mode", t.departmentMode())
                .and("customer_scope_mode", t.customerMode())
                .and("project_scope_mode", t.projectMode())
                .and("effective_policy_hash", hash)
                .and("template_id", t.id())
                .and("template_revision", t.revision())
                .increment("policy_revision")
                .increment("row_version")
                .now("updated_at"), Values.of("organization_id", r.organizationId())
                .and("resource_id", r.resourceId())
                .and("acl_origin", "TEMPLATE"));
        owned("iam.resource_scope_values").delete(Values.of("resource_id", r.resourceId())
                .and("dimension", "DEPARTMENT"));
        if ("RESTRICTED".equals(t.departmentMode())) {
            owned("iam.resource_scope_values").insert(Values.of()
                    .orNull("resource_id", r.resourceId())
                    .and("dimension", "DEPARTMENT")
                    .orNull("department_id", r.departmentId()));
        }
    }

    @Override
    public void updatePolicy(UUID resource, UUID acl, UUID parent, String origin, boolean inherit, UUID direct, String reason) {
        // [고유 SQL] 값이 조건에 따라 달라짐(case)
        jdbc.sql("""
                update iam.resource_policies p set acl_id = :acl, parent_resource_id = :parent,
                    acl_origin = :origin, inherit_acl = :inherit, direct_acl_id = :direct, override_reason = :reason,
                    template_id = case when :origin = 'INHERITED' then null else p.template_id end,
                    template_revision = case when :origin = 'INHERITED' then null else p.template_revision end,
                    policy_revision = p.policy_revision + 1, row_version = p.row_version + 1, updated_at = now(),
                    effective_policy_hash = sha256(convert_to(encode(p.effective_policy_hash, 'hex')
                        || ':' || cast(:acl as text) || ':' || coalesce(cast(:parent as text), '')
                        || ':' || (p.policy_revision + 1)::text, 'UTF8'))
                 where p.resource_id = :id
                """).param("acl", acl).param("parent", parent).param("origin", origin).param("inherit", inherit)
                .param("direct", direct).param("reason", reason).param("id", resource).update();
    }

    @Override
    public Optional<EmergencyAccessTarget> lockTarget(UUID organization, UUID resource) {
        return jdbc.sql("""
                select p.resource_id, r.resource_type, p.owner_department_id, p.classification_level, p.blocked
                  from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                 where p.organization_id = :org and p.resource_id = :id
                 for update of p
                """).param("org", organization).param("id", resource)
                .query((rs, i) -> new EmergencyAccessTarget(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getObject(4, Integer.class), rs.getBoolean(5))).optional();
    }

    @Override
    public Optional<UUID> policyAcl(UUID organization, UUID resource) {
        return jdbc.sql("select acl_id from iam.resource_policies where organization_id = :org and resource_id = :id")
                .param("org", organization).param("id", resource).query(UUID.class).optional();
    }

    @Override
    public void transferBySuccession(UUID event, UUID successor) {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        jdbc.sql("""
                update iam.resource_policies p set owner_department_id = :successor, acl_origin = 'OVERRIDE',
                    inherit_acl = false, direct_acl_id = null, override_reason = 'Department succession without new access',
                    policy_revision = p.policy_revision + 1, row_version = p.row_version + 1, updated_at = now(),
                    effective_policy_hash = sha256(convert_to(encode(effective_policy_hash, 'hex')
                          || ':' || cast(:successor as text), 'UTF8'))
                from iam.succession_items item where item.event_id = :event and item.resource_id = p.resource_id
                  and item.state = 'RESOLVED'
                """).param("successor", successor).param("event", event).update();
    }

    @Override
    public List<AclResource> ownedBy(UUID organization, UUID department) {
        return jdbc.sql("""
                select resource_id, policy_revision, classification_level from iam.resource_policies
                 where organization_id = :org and owner_department_id = :dept order by resource_id
                """).param("org", organization).param("dept", department).query((r, i) ->
                new AclResource(r.getObject(1, UUID.class), r.getLong(2), r.getObject(3, Integer.class))).list();
    }

    @Override
    public void touch(UUID resource, long expectedVersion) {
        updateWhere(Values.of()
                .increment("row_version")
                .now("updated_at"), Values.of("resource_id", resource)
                .and("row_version", expectedVersion));
    }
}
