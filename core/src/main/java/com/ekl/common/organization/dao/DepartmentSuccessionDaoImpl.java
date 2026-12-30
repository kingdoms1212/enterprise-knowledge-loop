// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S019] 2026-11-29 조직 승계 시 폐지 부서 규칙을 승계 부서로 이관
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.common.organization.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.organization.DepartmentSuccession;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DepartmentSuccessionDaoImpl extends BaseDao<DepartmentSuccessionDaoImpl.ItemRow> implements DepartmentSuccessionDao {
    record ItemRow(UUID eventId, UUID organizationId, UUID resourceId, String resourceType, String state) {
    }
    private static final String EVENTS = """
            select e.id, e.department_id, s.to_department_id, e.requested_by, e.status, e.row_version,
                   e.effective_at, (e.impact_json ->> 'resources')::integer,
                   (e.impact_json ->> 'high_class')::integer, e.impact_json ->> 'hash'
              from iam.org_change_events e join iam.department_successions s on s.event_id = e.id and s.is_primary
               and s.organization_id = e.organization_id and s.from_department_id = e.department_id
             where e.organization_id = :org and e.change_type = 'ABOLISH'
            """;
    private final JdbcClient jdbc;

    DepartmentSuccessionDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.succession_items", ItemRow.class).open().id(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public List<DepartmentSuccession.Department> departments(UUID organization) {
        return jdbc.sql("""
                select id, name from iam.departments where organization_id = :org and active
                 and valid_from <= now() and (valid_to is null or valid_to > now()) order by name, id
                """).param("org", organization).query((row, index) -> new DepartmentSuccession.Department(
                        row.getObject(1, UUID.class), row.getString(2))).list();
    }

    @Override
    public List<DepartmentSuccession.Event> events(UUID organization) {
        return jdbc.sql(EVENTS + " order by e.created_at desc, e.id desc limit 100")
                .param("org", organization).query(this::event).list();
    }

    @Override
    public Optional<DepartmentSuccession.Event> find(UUID organization, UUID id) {
        return jdbc.sql(EVENTS + " and e.id = :id").param("org", organization)
                .param("id", id).query(this::event).optional();
    }

    @Override
    public boolean eligible(UUID organization, UUID source, UUID successor) {
        return jdbc.sql("""
                select count(*) = 2 and not exists (select 1 from iam.departments
                           where organization_id = :org and parent_id = :source and active)
                  from iam.departments where organization_id = :org and id in (:source, :successor) and active
                   and valid_from <= now() and (valid_to is null or valid_to > now())
                """).param("org", organization).param("source", source).param("successor", successor)
                .query(Boolean.class).single();
    }

    @Override
    public UUID create(SessionContext session, DepartmentSuccession.Create input) {
        var id = jdbc.sql("""
                insert into iam.org_change_events (organization_id, change_type, department_id, effective_at, requested_by)
                values (:org, 'ABOLISH', :source, :time, :actor) returning id
                """).param("org", session.organizationId()).param("source", input.source())
                .param("time", input.effectiveAt()).param("actor", session.accountId()).query(UUID.class).single();
        jdbc.sql("""
                insert into iam.department_successions (event_id, organization_id, from_department_id, to_department_id, created_by)
                values (:id, :org, :source, :successor, :actor)
                """).param("id", id).param("org", session.organizationId()).param("source", input.source())
                .param("successor", input.successor()).param("actor", session.accountId()).update();
        return id;
    }

    @Override
    public List<Resource> resources(UUID organization, UUID owner) {
        return jdbc.sql("""
                select resource_id, policy_revision, classification_level from iam.resource_policies
                 where organization_id = :org and owner_department_id = :dept order by resource_id
                """).param("org", organization).param("dept", owner).query((r, i) ->
                new Resource(r.getObject(1, UUID.class), r.getLong(2), r.getObject(3, Integer.class))).list();
    }

    @Override
    public List<Approval> approvals(UUID event) {
        return jdbc.sql("""
                select u.person_id, approval_kind from iam.org_change_approvals a join iam.users u on u.id = a.approver_id
                 where a.event_id = :id
                """).param("id", event).query((r, i) -> new Approval(r.getObject(1, UUID.class), r.getString(2))).list();
    }

    @Override
    public void approve(SessionContext session, UUID id, String kind, String comment) {
        jdbc.sql("""
                insert into iam.org_change_approvals (event_id, organization_id, approver_id, approval_kind, comment)
                values (:id, :org, :actor, :kind, :comment)
                """).param("id", id).param("org", session.organizationId()).param("actor", session.accountId())
                .param("kind", kind).param("comment", comment).update();
    }

    @Override
    public void transition(SessionContext session, UUID event, String state, Integer count, Integer highClass, String hash) {
        jdbc.sql("""
                update iam.org_change_events set status = :state, row_version = row_version + 1,
                    status_changed_by = :actor, status_changed_at = now(),
                    applied_at = case when :state = 'APPLIED' then now() end,
                    impact_json = case when cast(:hash as text) is null then impact_json else
                        jsonb_build_object('resources', cast(:count as integer), 'high_class', cast(:high as integer),
                                           'hash', cast(:hash as text)) end
                 where id = :id and organization_id = :org
                """).param("org", session.organizationId()).param("id", event).param("actor", session.accountId())
                .param("state", state).param("count", count).param("high", highClass).param("hash", hash).update();
    }

    @Override
    public boolean inEffect(UUID event) {
        return jdbc.sql("select effective_at <= statement_timestamp() from iam.org_change_events where id = :id")
                .param("id", event).query(Boolean.class).single();
    }

    @Override
    public void apply(SessionContext session, DepartmentSuccession.Event event) {
        jdbc.sql("""
                insert into iam.succession_items (event_id, organization_id, resource_id, resource_type,
                    classification_level, source_department_id, successor_department_id)
                select :id, p.organization_id, p.resource_id, r.resource_type, p.classification_level, :source, :successor
                  from iam.resource_policies p join iam.secured_resources r on r.id = p.resource_id
                 where p.organization_id = :org and p.owner_department_id = :source
                """).param("id", event.id()).param("org", session.organizationId())
                .param("source", event.source()).param("successor", event.successor()).update();
        transferLowRiskAssets(session.organizationId(), event);
        jdbc.sql("""
                update iam.departments set active = false, valid_to = statement_timestamp() where organization_id = :org and id = :source
                """).param("org", session.organizationId()).param("source", event.source()).update();
    }

    private void transferLowRiskAssets(UUID organization, DepartmentSuccession.Event event) {
        jdbc.sql("""
                with recursive tree(root, id) as (
                    select f.id, f.id from intake.document_folders f where f.organization_id = :org
                       and f.owner_department_id = :source and f.parent_id is null
                       and not exists (select 1 from intake.document_folders dst
                         where dst.organization_id = :org and dst.owner_department_id = :successor and dst.parent_id is null
                           and dst.archived_at is null and f.archived_at is null
                           and lower(btrim(dst.name)) = lower(btrim(f.name)))
                    union
                    select tree.root, child.id from tree join intake.document_folders child on child.parent_id = tree.id
                      where child.organization_id = :org and child.owner_department_id = :source
                ), members as (
                    select root, id from tree
                    union all
                    select tree.root, d.id from tree join intake.documents d on d.folder_id = tree.id
                     where d.owner_department_id = :source
                ), eligible_roots as (
                    select m.root from members m
                     left join iam.resource_policies p on p.resource_id = m.id and p.organization_id = :org
                     group by m.root
                    having bool_and(coalesce(p.owner_department_id = :source and p.classification_level <= 1
                                        and not p.blocked and p.acl_origin <> 'OVERRIDE', false))
                ), transferable as (
                    select m.id from members m join eligible_roots r on r.root = m.root
                    union all
                    select d.id from intake.documents d join iam.resource_policies p on p.resource_id = d.id
                     where d.owner_department_id = :source and d.folder_id is null and p.organization_id = :org
                       and p.owner_department_id = :source and p.classification_level <= 1
                       and not p.blocked and p.acl_origin <> 'OVERRIDE'
                )
                update iam.succession_items set state = 'RESOLVED'
                 where event_id = :event and resource_id in (select id from transferable)
                """).param("org", organization).param("source", event.source()).param("successor", event.successor())
                .param("event", event.id()).update();
        jdbc.sql("set constraints intake.document_folders_parent_fk, intake.documents_folder_fk deferred").update();
        jdbc.sql("""
                update intake.document_folders f set owner_department_id = :successor
                from iam.succession_items item where item.event_id = :event and item.resource_id = f.id and item.state = 'RESOLVED'
                """).param("successor", event.successor()).param("event", event.id()).update();
        jdbc.sql("""
                update intake.documents d set owner_department_id = :successor, row_version = row_version + 1
                from iam.succession_items item where item.event_id = :event and item.resource_id = d.id and item.state = 'RESOLVED'
                """).param("successor", event.successor()).param("event", event.id()).update();
        jdbc.sql("""
                update iam.resource_policies p set owner_department_id = :successor, acl_origin = 'OVERRIDE',
                    inherit_acl = false, direct_acl_id = null, override_reason = 'Department succession without new access',
                    policy_revision = p.policy_revision + 1, row_version = p.row_version + 1, updated_at = now(),
                    effective_policy_hash = sha256(convert_to(encode(effective_policy_hash, 'hex')
                          || ':' || cast(:successor as text), 'UTF8'))
                from iam.succession_items item where item.event_id = :event and item.resource_id = p.resource_id
                  and item.state = 'RESOLVED'
                """).param("successor", event.successor()).param("event", event.id()).update();
        jdbc.sql("set constraints intake.document_folders_parent_fk, intake.documents_folder_fk immediate").update();
    }

    @Override
    public List<UUID> transferred(UUID event) {
        return jdbc.sql("""
                select resource_id from iam.succession_items
                 where event_id = :id and state = 'RESOLVED' order by resource_id
                """).param("id", event).query(UUID.class).list();
    }

    @Override
    public List<DepartmentSuccession.Item> items(UUID organization, UUID event) {
        return jdbc.sql("""
                select resource_id, resource_type, classification_level, state from iam.succession_items
                 where organization_id = :org and event_id = :id order by resource_type, resource_id limit 100
                """).param("org", organization).param("id", event).query((r, i) -> new DepartmentSuccession.Item(
                        r.getObject(1, UUID.class), r.getString(2), r.getObject(3, Integer.class), r.getString(4))).list();
    }

    @Override
    public void audit(SessionContext session, UUID id, String action) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id, decision)
                values (:org, :actor, :action, 'ORG_CHANGE', :id, 'ALLOW')
                """).param("org", session.organizationId()).param("actor", session.accountId()).param("id", id)
                .param("action", action).update();
    }

    private DepartmentSuccession.Event event(ResultSet r, int i) throws SQLException {
        return new DepartmentSuccession.Event(r.getObject(1, UUID.class), r.getObject(2, UUID.class),
                r.getObject(3, UUID.class), r.getObject(4, UUID.class), r.getString(5), r.getLong(6),
                r.getObject(7, OffsetDateTime.class), r.getObject(8, Integer.class), r.getObject(9, Integer.class), r.getString(10));
    }

    @Override
    public java.util.Optional<UUID> departmentPrincipal(UUID organization, UUID department) {
        return jdbc.sql("""
                select id from iam.principals where organization_id = :org and kind = 'DEPARTMENT' and department_id = :dept
                """).param("org", organization).param("dept", department).query(UUID.class).optional();
    }

    @Override
    public UUID ensureDepartmentPrincipal(UUID organization, UUID department) {
        return departmentPrincipal(organization, department).orElseGet(() -> jdbc.sql("""
                insert into iam.principals (organization_id, kind, department_id) values (:org, 'DEPARTMENT', :dept)
                returning id
                """).param("org", organization).param("dept", department).query(UUID.class).single());
    }
}
