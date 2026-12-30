// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.common.acl.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.blo.CommandRules;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class EmergencyAccessDaoImpl extends BaseDao<EmergencyAccessDaoImpl.GrantRow> implements EmergencyAccessDao {
    /** An emergency access grant; who may see it is decided by the requester and approver rules, not by READ. */
    record GrantRow(UUID id, UUID organizationId, UUID resourceId, UUID requesterId, String state, int rowVersion) {
    }
    private static final String GRANT = """
            select g.id, g.resource_id, r.resource_type, d.name, p.owner_department_id, p.classification_level,
                   g.requester_id, u.display_name, g.reason, g.requested_minutes, g.state, g.created_at, g.expires_at,
                   g.decision_reason, g.revoke_reason, g.row_version
              from iam.emergency_access_grants g
              join iam.secured_resources r on r.id = g.resource_id
              join iam.resource_policies p on p.resource_id = g.resource_id
              left join iam.departments d on d.id = p.owner_department_id
              join iam.users u on u.id = g.requester_id
             where g.organization_id = :org
            """;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    EmergencyAccessDaoImpl(JdbcClient jdbc, JsonMapper json) {
        super(jdbc, Table.of("iam.emergency_access_grants", GrantRow.class).open());
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<Integer> assignmentClearance(UUID assignment) {
        return jdbc.sql("""
                select e.clearance_level from iam.assignments a join iam.employments e on e.id = a.employment_id
                 where a.id = :id and e.clearance_level is not null
                """).param("id", assignment).query(Integer.class).optional();
    }

    @Override
    public Optional<Integer> accountClearance(UUID organization, UUID account) {
        return jdbc.sql("""
                select max(e.clearance_level) from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                 where u.id = :id and u.organization_id = :org and e.status = 'ACTIVE'
                   and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                """).param("id", account).param("org", organization).query(Integer.class).optional();
    }

    @Override
    public Optional<Target> lockTarget(UUID organization, UUID resource) {
        return jdbc.sql("""
                select p.resource_id, r.resource_type, p.owner_department_id, p.classification_level, p.blocked
                  from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                 where p.organization_id = :org and p.resource_id = :id
                 for update of p
                """).param("org", organization).param("id", resource)
                .query((rs, i) -> new Target(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getObject(4, Integer.class), rs.getBoolean(5))).optional();
    }

    @Override
    public UUID create(UUID organization, UUID resource, UUID requester, String reason, int minutes) {
        return jdbc.sql("""
                insert into iam.emergency_access_grants (organization_id, resource_id, requester_id, reason, requested_minutes)
                values (:org, :resource, :requester, :reason, :minutes) returning id
                """).param("org", organization).param("resource", resource).param("requester", requester)
                .param("reason", reason).param("minutes", minutes).query(UUID.class).single();
    }

    @Override
    public Optional<Grant> lock(UUID organization, UUID id) {
        return jdbc.sql(GRANT + " and g.id = :id for update of g").param("org", organization).param("id", id)
                .query(this::grant).optional();
    }

    @Override
    public List<Grant> list(UUID organization, UUID requester, String state) {
        return jdbc.sql(GRANT + """
                   and (cast(:requester as uuid) is null or g.requester_id = :requester)
                   and (cast(:state as text) is null or g.state = :state)
                 order by (g.state = 'REQUESTED') desc, g.created_at desc, g.id limit 100
                """).param("org", organization).param("requester", requester).param("state", state)
                .query(this::grant).list();
    }

    @Override
    public void approve(Grant grant, UUID actor, String reason, OffsetDateTime from, OffsetDateTime until) {
        jdbc.sql("""
                update iam.emergency_access_grants set state = 'APPROVED', decided_by = :actor, decided_at = :from,
                    decision_reason = :reason, valid_from = :from, expires_at = :until, row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("actor", actor).param("reason", reason).param("from", from).param("until", until)
                .param("id", grant.id()).param("version", grant.rowVersion()).update();
    }

    @Override
    public void reject(Grant grant, UUID actor, String reason) {
        jdbc.sql("""
                update iam.emergency_access_grants set state = 'REJECTED', decided_by = :actor, decided_at = now(),
                    decision_reason = :reason, row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("actor", actor).param("reason", reason).param("id", grant.id())
                .param("version", grant.rowVersion()).update();
    }

    @Override
    public void revoke(Grant grant, UUID actor, String reason) {
        jdbc.sql("""
                update iam.emergency_access_grants set state = 'REVOKED', revoked_by = :actor, revoked_at = now(),
                    revoke_reason = :reason, row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("actor", actor).param("reason", reason).param("id", grant.id())
                .param("version", grant.rowVersion()).update();
    }

    @Override
    public void cancel(Grant grant) {
        jdbc.sql("""
                update iam.emergency_access_grants set state = 'CANCELLED', row_version = row_version + 1
                 where id = :id and row_version = :version
                """).param("id", grant.id()).param("version", grant.rowVersion()).update();
    }

    @Override
    public UUID userPrincipal(UUID organization, UUID account) {
        jdbc.sql("""
                insert into iam.principals (organization_id, kind, user_id, person_id)
                select u.organization_id, 'USER', u.id, u.person_id from iam.users u
                 where u.id = :id and u.organization_id = :org
                   and not exists (select 1 from iam.principals p where p.kind = 'USER' and p.user_id = u.id)
                """).param("id", account).param("org", organization).update();
        return jdbc.sql("select id from iam.principals where kind = 'USER' and user_id = :id and organization_id = :org")
                .param("id", account).param("org", organization).query(UUID.class).single();
    }

    @Override
    public List<Entry> entries(UUID acl) {
        return jdbc.sql("""
                select principal_id, action, effect, valid_from, expires_at, emergency_grant_id from iam.aces
                 where acl_id = :acl
                 order by principal_id, action, effect, valid_from, expires_at nulls last, emergency_grant_id nulls first
                """).param("acl", acl).query((rs, i) -> new Entry(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3), rs.getObject(4, OffsetDateTime.class), rs.getObject(5, OffsetDateTime.class),
                        rs.getObject(6, UUID.class))).list();
    }

    @Override
    public UUID writeEmergencyAcl(UUID organization, UUID actor, List<Entry> entries) {
        var canonical = json.writeValueAsString(entries);
        var hash = CommandRules.digest("ACL-EMERGENCY-v1", canonical);
        jdbc.sql("""
                insert into iam.acls (organization_id, canonical_hash, canonical_json, policy_version, created_by)
                values (:org, :hash, cast(:canonical as jsonb), 1, :actor)
                on conflict (organization_id, canonical_hash) do nothing
                """).param("org", organization).param("hash", hash).param("canonical", canonical)
                .param("actor", actor).update();
        var id = jdbc.sql("select id from iam.acls where organization_id = :org and canonical_hash = :hash")
                .param("org", organization).param("hash", hash).query(UUID.class).single();
        for (var entry : entries) {
            jdbc.sql("""
                    insert into iam.aces (acl_id, principal_id, action, effect, valid_from, expires_at, created_by,
                        emergency_grant_id)
                    values (:acl, :principal, :action, :effect, :from, :until, :actor, :grant) on conflict do nothing
                    """).param("acl", id).param("principal", entry.principalId()).param("action", entry.action())
                    .param("effect", entry.effect()).param("from", entry.validFrom()).param("until", entry.expiresAt())
                    .param("actor", actor).param("grant", entry.grant()).update();
        }
        return id;
    }

    @Override
    public Optional<UUID> policyAcl(UUID organization, UUID resource) {
        return jdbc.sql("select acl_id from iam.resource_policies where organization_id = :org and resource_id = :id")
                .param("org", organization).param("id", resource).query(UUID.class).optional();
    }

    @Override
    public void audit(UUID organization, UUID actor, UUID resource, String type, String action, UUID grant,
                      UUID ownerDepartment) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                    decision, reason_code, after_meta)
                values (:org, :actor, :action, :type, :resource, 'ALLOW', :action,
                    jsonb_build_object('emergency_grant_id', cast(:grant as text),
                                       'notify_department_id', cast(:department as text)))
                """).param("org", organization).param("actor", actor).param("action", action).param("type", type)
                .param("resource", resource).param("grant", grant).param("department", ownerDepartment).update();
    }

    private Grant grant(ResultSet rs, int i) throws SQLException {
        return new Grant(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getObject(5, UUID.class), rs.getObject(6, Integer.class), rs.getObject(7, UUID.class),
                rs.getString(8), rs.getString(9), rs.getInt(10), rs.getString(11),
                rs.getObject(12, OffsetDateTime.class), rs.getObject(13, OffsetDateTime.class), rs.getString(14),
                rs.getString(15), rs.getLong(16));
    }
}
