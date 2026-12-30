// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: PolicyChangeDao에서 조회만 떼어 낸 QueryDao
package com.ekl.common.acl.dao;

import com.ekl.common.acl.PolicyChangeResource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.dao.QueryDao;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PolicyChangeQueryDaoImpl extends QueryDao implements PolicyChangeQueryDao {
    private static final String RESOURCES = """
            select p.resource_id, p.organization_id, r.resource_type, p.owner_department_id, p.acl_id,
                   p.policy_revision, coalesce(d.row_version, p.row_version), p.classification_level,
                   p.parent_resource_id, p.acl_origin, p.inherit_acl, p.direct_acl_id, p.blocked
              from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
              left join intake.document_folders f on r.resource_type = 'FOLDER' and f.id = p.resource_id
              left join intake.documents d on r.resource_type = 'DOCUMENT' and d.id = p.resource_id
             where p.organization_id = :org
               and ((f.id is not null and f.archived_at is null) or (d.id is not null and d.disposed_at is null))
            """;
    private static final String RULE = "select principal_id, action, effect, valid_from, expires_at from iam.aces ";
    PolicyChangeQueryDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<PolicyChangeResource> find(UUID organization, UUID id) {
        return sql(RESOURCES + " and p.resource_id = :id").param("org", organization)
                .param("id", id).query(this::resource).optional();
    }

    @Override
    public List<PolicyChangeResource> descendants(UUID organization, UUID id) {
        return sql("""
                with recursive tree(id) as (
                    select cast(:id as uuid)
                    union
                    select p.resource_id from iam.resource_policies p join tree on p.parent_resource_id = tree.id
                     where p.organization_id = :org
                )
                """ + RESOURCES + """
                  and p.resource_id in (select tree.id from tree where tree.id <> :id)
                 order by p.resource_id
                """).param("org", organization).param("id", id).query(this::resource).list();
    }

    @Override
    public List<PolicyChange.Folder> folders(UUID organization, UUID department) {
        return sql("""
                select id, name from intake.document_folders where organization_id = :org
                 and owner_department_id = :department and archived_at is null order by name, id
                """).param("org", organization).param("department", department)
                .query((rs, index) -> new PolicyChange.Folder(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public List<PolicyChange.Principal> principals(UUID organization) {
        return sql("""
                select p.id, coalesce(u.display_name, d.name, p.kind || ' ' || p.id::text), p.kind
                  from iam.principals p
                  left join iam.users u on u.id = p.user_id and u.organization_id = p.organization_id
                  left join iam.departments d on d.id = p.department_id and d.organization_id = p.organization_id
                 where p.organization_id = :org order by p.kind, 2, p.id limit 200
                """).param("org", organization).query((rs, index) -> new PolicyChange.Principal(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
    }

    @Override
    public boolean principalExists(UUID organization, UUID principal) {
        return sql("select exists (select 1 from iam.principals where organization_id = :org and id = :id)")
                .param("org", organization).param("id", principal).query(Boolean.class).single();
    }

    @Override
    public List<PolicyChange.Rule> rules(UUID acl) {
        return sql(RULE + """
                where acl_id = :acl and emergency_grant_id is null
                order by principal_id, action, effect, valid_from, expires_at nulls last
                """).param("acl", acl).query(this::rule).list();
    }

    @Override
    public Set<PolicyChange.Rule> ancestorDenials(UUID organization, UUID parent) {
        if (parent == null) return Set.of();
        return new LinkedHashSet<>(sql("""
                with recursive path(id, parent_id, acl_id) as (
                    select resource_id, parent_resource_id, acl_id from iam.resource_policies
                      where resource_id = :parent and organization_id = :org
                    union
                    select p.resource_id, p.parent_resource_id, p.acl_id from iam.resource_policies p
                       join path on path.parent_id = p.resource_id where p.organization_id = :org
                )
                """ + RULE + " where acl_id in (select path.acl_id from path) and effect = 'DENY'")
                .param("org", organization).param("parent", parent).query(this::rule).list());
    }

    @Override
    public boolean denyEnabled(UUID organization) {
        return sql("select deny_rules_enabled from iam.policy_settings where organization_id = :org")
                .param("org", organization).query(Boolean.class).optional().orElse(false);
    }

    @Override
    public boolean emergencyRule(UUID acl) {
        return sql("select exists (select 1 from iam.aces where acl_id = :acl and emergency_grant_id is not null)")
                .param("acl", acl).query(Boolean.class).single();
    }

    @Override
    public boolean sameScope(PolicyChangeResource source, PolicyChangeResource destination) {
        return sql("""
                select a.department_scope_mode = b.department_scope_mode
                   and a.customer_scope_mode = b.customer_scope_mode and a.project_scope_mode = b.project_scope_mode
                   and a.sharing_scope = b.sharing_scope
                   and not exists (
                       (select dimension, department_id, customer_id, project_id from iam.resource_scope_values where resource_id = a.resource_id
                        except select dimension, department_id, customer_id, project_id from iam.resource_scope_values where resource_id = b.resource_id)
                       union all
                       (select dimension, department_id, customer_id, project_id from iam.resource_scope_values where resource_id = b.resource_id
                        except select dimension, department_id, customer_id, project_id from iam.resource_scope_values where resource_id = a.resource_id)
                   )
                from iam.resource_policies a, iam.resource_policies b where a.resource_id = :from and b.resource_id = :to
                """).param("from", source.id()).param("to", destination.id()).query(Boolean.class).single();
    }

    @Override
    public Optional<UUID> person(UUID organization, UUID account) {
        return sql("select person_id from iam.users where organization_id = :org and id = :id and person_id is not null")
                .param("org", organization).param("id", account).query(UUID.class).optional();
    }

    @Override
    public String overrideReason(UUID id) {
        return sql("select override_reason from iam.resource_policies where resource_id = :id")
                .param("id", id).query(String.class).single();
    }

    @Override
    public boolean authorIsPerson(UUID account, UUID person) {
        return sql("select exists(select 1 from iam.users where id = :user and person_id = :person)")
                .param("user", account).param("person", person).query(Boolean.class).single();
    }

    private PolicyChange.Rule rule(ResultSet rs, int index) throws SQLException {
        return new PolicyChange.Rule(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getObject(4, OffsetDateTime.class), rs.getObject(5, OffsetDateTime.class));
    }

    private PolicyChangeResource resource(ResultSet rs, int index) throws SQLException {
        return new PolicyChangeResource(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getLong(6), rs.getLong(7),
                rs.getObject(8, Integer.class), rs.getObject(9, UUID.class), rs.getString(10), rs.getBoolean(11),
                rs.getObject(12, UUID.class), rs.getBoolean(13));
    }
}
