// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.common.acl.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandRules;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.common.acl.AclPolicy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class PolicyChangeDaoImpl extends BaseDao<AclPolicy> implements PolicyChangeDao {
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
    private final JdbcClient jdbc;
    private final JsonMapper json;

    PolicyChangeDaoImpl(JdbcClient jdbc, JsonMapper json) {
        super(jdbc, Table.of("iam.resource_policies", AclPolicy.class).secured("resource_id").id("resource_id"));
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<Resource> find(UUID organization, UUID id) {
        return jdbc.sql(RESOURCES + " and p.resource_id = :id").param("org", organization)
                .param("id", id).query(this::resource).optional();
    }

    @Override
    public List<Resource> descendants(UUID organization, UUID id) {
        return jdbc.sql("""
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
        return jdbc.sql("""
                select id, name from intake.document_folders where organization_id = :org
                 and owner_department_id = :department and archived_at is null order by name, id
                """).param("org", organization).param("department", department)
                .query((rs, index) -> new PolicyChange.Folder(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public List<PolicyChange.Principal> principals(UUID organization) {
        return jdbc.sql("""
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
        return jdbc.sql("select exists (select 1 from iam.principals where organization_id = :org and id = :id)")
                .param("org", organization).param("id", principal).query(Boolean.class).single();
    }

    @Override
    public List<PolicyChange.Rule> rules(UUID acl) {
        return jdbc.sql(RULE + """
                where acl_id = :acl and emergency_grant_id is null
                order by principal_id, action, effect, valid_from, expires_at nulls last
                """).param("acl", acl).query(this::rule).list();
    }

    @Override
    public Set<PolicyChange.Rule> ancestorDenials(UUID organization, UUID parent) {
        if (parent == null) return Set.of();
        return new LinkedHashSet<>(jdbc.sql("""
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
        return jdbc.sql("select deny_rules_enabled from iam.policy_settings where organization_id = :org")
                .param("org", organization).query(Boolean.class).optional().orElse(false);
    }

    @Override
    public boolean emergencyRule(UUID acl) {
        return jdbc.sql("select exists (select 1 from iam.aces where acl_id = :acl and emergency_grant_id is not null)")
                .param("acl", acl).query(Boolean.class).single();
    }

    @Override
    public boolean sameScope(Resource source, Resource destination) {
        return jdbc.sql("""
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
    public UUID writeAcl(SessionContext session, List<PolicyChange.Rule> rules) {
        var canonical = json.writeValueAsString(rules);
        var hash = CommandRules.digest("ACL-EDIT-v1", canonical);
        jdbc.sql("""
                insert into iam.acls (organization_id, canonical_hash, canonical_json, policy_version, created_by)
                values (:org, :hash, cast(:canonical as jsonb), 1, :actor)
                on conflict (organization_id, canonical_hash) do nothing
                """).param("org", session.organizationId()).param("hash", hash).param("canonical", canonical)
                .param("actor", session.accountId()).update();
        var id = jdbc.sql("select id from iam.acls where organization_id = :org and canonical_hash = :hash")
                .param("org", session.organizationId()).param("hash", hash).query(UUID.class).single();
        for (var entry : rules) {
            jdbc.sql("""
                    insert into iam.aces (acl_id, principal_id, action, effect, valid_from, expires_at, created_by)
                    values (:acl, :principal, :action, :effect, :from, :until, :actor) on conflict do nothing
                    """).param("acl", id).param("principal", entry.principalId()).param("action", entry.action())
                    .param("effect", entry.effect()).param("from", entry.validFrom()).param("until", entry.expiresAt())
                    .param("actor", session.accountId()).update();
        }
        return id;
    }

    @Override
    public void updatePolicy(Resource resource, UUID acl, UUID parent, String origin, boolean inherit, UUID direct, String reason) {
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
                .param("direct", direct).param("reason", reason).param("id", resource.id()).update();
    }

    @Override
    public void move(Resource resource, UUID parent) {
        var sql = "FOLDER".equals(resource.type())
                ? "update intake.document_folders set parent_id = :parent where id = :id"
                : "update intake.documents set folder_id = :parent, row_version = row_version + 1 where id = :id";
        jdbc.sql(sql).param("parent", parent).param("id", resource.id()).update();
    }

    @Override
    public void syncIndexes(UUID organization, List<UUID> changed) {
        jdbc.sql("""
                update knowledge.index_revisions i set policy_revision = p.policy_revision,
                    effective_policy_hash = p.effective_policy_hash,
                    security_metadata = i.security_metadata || jsonb_build_object('acl_id', p.acl_id)
                  from intake.documents d join iam.resource_policies p on p.resource_id = d.id
                 where p.organization_id = :org and p.resource_id in (:ids)
                   and i.id = d.active_index_revision_id and i.superseded_at is null
                """).param("org", organization).param("ids", changed).update();
        jdbc.sql("""
                update knowledge.chunks c set acl_id = p.acl_id, policy_epoch = e.revision
                  from intake.documents d join iam.resource_policies p on p.resource_id = d.id
                  join iam.policy_epoch e on e.organization_id = p.organization_id
                 where p.organization_id = :org and p.resource_id in (:ids) and c.index_revision_id = d.active_index_revision_id
                """).param("org", organization).param("ids", changed).update();
    }

    @Override
    public UUID propose(SessionContext session, Resource resource, String type, String hash, String payload, String reason) {
        return jdbc.sql("""
                insert into iam.policy_change_requests (organization_id, target_resource_id, change_type, is_expansion,
                    expected_revision, change_hash, payload, reason, requested_by)
                values (:org, :resource, :type, true, :revision, decode(:hash, 'hex'), cast(:payload as jsonb), :reason, :actor)
                returning id
                """).param("org", session.organizationId()).param("resource", resource.id()).param("type", type)
                .param("revision", resource.revision()).param("hash", hash).param("payload", payload)
                .param("reason", reason).param("actor", session.accountId()).query(UUID.class).single();
    }

    @Override
    public List<PolicyChange.Pending> pending(UUID organization) {
        return jdbc.sql("""
                select id, target_resource_id, change_type, reason, state, row_version, created_at, payload::text
                  from iam.policy_change_requests where organization_id = :org
                   and change_type in ('ACL_RULES','DOCUMENT_MOVE','FOLDER_MOVE')
                 order by (state = 'PENDING') desc, created_at desc, id desc limit 100
                """).param("org", organization).query(this::mapPending).list();
    }

    @Override
    public Optional<Proposal> lockProposal(UUID organization, UUID id) {
        return jdbc.sql("""
                select id, target_resource_id, change_type, change_hash, payload::text, reason, state, row_version, requested_by
                  from iam.policy_change_requests where organization_id = :org and id = :id
                    and change_type in ('ACL_RULES','DOCUMENT_MOVE','FOLDER_MOVE') for update
                """).param("org", organization).param("id", id).query((rs, index) -> new Proposal(
                        rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBytes(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getLong(8), rs.getObject(9, UUID.class))).optional();
    }

    @Override
    public Optional<PolicyChange.Pending> proposalSummary(UUID organization, UUID id) {
        return jdbc.sql("""
                select id, target_resource_id, change_type, reason, state, row_version, created_at, payload::text
                  from iam.policy_change_requests where organization_id = :org and id = :id
                """).param("org", organization).param("id", id).query(this::mapPending).optional();
    }

    private PolicyChange.Pending mapPending(ResultSet rs, int index) throws SQLException {
        var type = rs.getString(3);
        var payload = rs.getString(8);
        return new PolicyChange.Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), type,
                rs.getString(4), rs.getString(5), rs.getLong(6), rs.getObject(7, OffsetDateTime.class),
                "ACL_RULES".equals(type) ? json.readValue(payload, PolicyChange.Edit.class) : null,
                "ACL_RULES".equals(type) ? null : json.readValue(payload, PolicyChange.Move.class));
    }

    @Override
    public Optional<UUID> person(UUID organization, UUID account) {
        return jdbc.sql("select person_id from iam.users where organization_id = :org and id = :id and person_id is not null")
                .param("org", organization).param("id", account).query(UUID.class).optional();
    }

    @Override
    public String overrideReason(UUID id) {
        return jdbc.sql("select override_reason from iam.resource_policies where resource_id = :id")
                .param("id", id).query(String.class).single();
    }

    @Override
    public boolean authorIsPerson(UUID account, UUID person) {
        return jdbc.sql("select exists(select 1 from iam.users where id = :user and person_id = :person)")
                .param("user", account).param("person", person).query(Boolean.class).single();
    }

    @Override
    public void decide(SessionContext session, Proposal request, String state, String reason) {
        if (!"INVALIDATED".equals(state)) {
            jdbc.sql("""
                    insert into iam.policy_change_approvals
                        (request_id, approver_id, approval_kind, change_hash, decision, reason)
                    values (:id, :actor, 'POLICY', :hash, :decision, :reason)
                    """).param("id", request.id()).param("actor", session.accountId()).param("hash", request.hash())
                    .param("decision", "APPLIED".equals(state) ? "APPROVE" : "REJECT").param("reason", reason).update();
        }
        jdbc.sql("""
                update iam.policy_change_requests set state = :state, row_version = row_version + 1,
                    applied_at = case when :state = 'APPLIED' then now() end where id = :id
                """).param("state", state).param("id", request.id()).update();
    }

    @Override
    public void audit(SessionContext session, UUID resource, String type, String action, String reason) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type,
                    target_resource_id, decision, reason_code)
                values (:org, :actor, :action, :type, :id, 'ALLOW', :reason)
                """).param("org", session.organizationId()).param("actor", session.accountId()).param("action", action)
                .param("type", type).param("id", resource).param("reason", reason).update();
    }

    private PolicyChange.Rule rule(ResultSet rs, int index) throws SQLException {
        return new PolicyChange.Rule(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getObject(4, OffsetDateTime.class), rs.getObject(5, OffsetDateTime.class));
    }

    private Resource resource(ResultSet rs, int index) throws SQLException {
        return new Resource(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getLong(6), rs.getLong(7),
                rs.getObject(8, Integer.class), rs.getObject(9, UUID.class), rs.getString(10), rs.getBoolean(11),
                rs.getObject(12, UUID.class), rs.getBoolean(13));
    }
}
