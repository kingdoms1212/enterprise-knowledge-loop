// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.distribution.dao;

import com.ekl.core.distribution.TargetDepartmentNode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.distribution.DistributionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DistributionCommandDaoImpl extends BaseDao<DistributionSummary> implements DistributionCommandDao {
    private final JdbcClient jdbc;

    DistributionCommandDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("distribution.distributions", DistributionSummary.class).secured("version_id"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Long> lockPublishedVersion(UUID organization, UUID version) {
        return jdbc.sql("""
                select v.row_version from knowledge.knowledge_versions v
                  join knowledge.knowledge k on k.id = v.knowledge_id
                  join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                 where v.id = :version and k.organization_id = :org and v.state = 'PUBLISHED'
                   and (v.effective_from is null or v.effective_from <= now())
                   and (v.expires_at is null or v.expires_at > now())
                 for update of v, p
                """).param("org", organization).param("version", version).query(Long.class).optional();
    }

    @Override
    public boolean withinApprovedDepartment(UUID organization, UUID version, UUID department) {
        return jdbc.sql("""
                select d.id from iam.departments d join iam.resource_policies p on p.organization_id = d.organization_id
                 where d.id = :dept and d.organization_id = :org and p.resource_id = :version
                   and d.active and d.valid_from <= now() and (d.valid_to is null or d.valid_to > now())
                   and (p.owner_department_id = d.id or exists (
                       select 1 from iam.resource_scope_values s where s.resource_id = p.resource_id
                        and s.dimension = 'DEPARTMENT' and s.department_id = d.id))
                   and (p.department_scope_mode = 'NOT_APPLICABLE' or exists (
                       select 1 from iam.resource_scope_values s where s.resource_id = p.resource_id
                        and s.dimension = 'DEPARTMENT' and s.department_id = d.id))
                 for share of d
                """).param("org", organization).param("version", version).param("dept", department)
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public void create(UUID id, UUID version, UUID actor, String reason, boolean acknowledgementRequired) {
        createPlanRow(id, version, actor, reason, acknowledgementRequired, "MANUAL");
    }

    @Override
    public void createAuto(UUID id, UUID version, UUID actor, String reason) {
        createPlanRow(id, version, actor, reason, true, "AUTO_ON_READY");
    }

    @Override
    public Optional<UUID> plannedAuto(UUID version) {
        return jdbc.sql("""
                select id from distribution.distributions
                where version_id = :version and trigger = 'AUTO_ON_READY' and state = 'PLANNED'
                for update
                """).param("version", version).query(UUID.class).optional();
    }

    private void createPlanRow(UUID id, UUID version, UUID actor, String reason, boolean acknowledgementRequired,
                               String trigger) {
        jdbc.sql("""
                insert into distribution.distributions (id, version_id, created_by, state, reason,
                    acknowledgement_required, audience_policy, idempotency_key, trigger)
                values (:id, :version, :actor, 'PLANNED', :reason, :ack, 'READABLE_ONLY', :key, :trigger)
                """).param("id", id).param("version", version).param("actor", actor)
                .param("reason", reason).param("ack", acknowledgementRequired)
                .param("key", trigger + "/" + id).param("trigger", trigger).update();
        transition(id, null, "PLANNED", actor);
    }

    @Override
    public void addTarget(UUID id, UUID version, UUID department) {
        jdbc.sql("""
                insert into distribution.distribution_targets (distribution_id, version_id, department_id, active)
                values (:id, :version, :dept, true)
                """).param("id", id).param("version", version).param("dept", department).update();
    }

    @Override
    public void addTarget(UUID id, UUID version, UUID department, boolean includeDescendants, boolean excluded) {
        jdbc.sql("""
                insert into distribution.distribution_targets (distribution_id, version_id, department_id, active,
                    include_descendants, excluded)
                values (:id, :version, :dept, true, :descendants, :excluded)
                """).param("id", id).param("version", version).param("dept", department)
                .param("descendants", includeDescendants).param("excluded", excluded).update();
    }

    @Override
    public List<TargetDepartmentNode> departments(UUID organization) {
        return jdbc.sql("""
                select d.id, d.name, d.parent_id from iam.departments d
                 where d.organization_id = :org and d.active and d.valid_from <= now()
                   and (d.valid_to is null or d.valid_to > now())
                 order by d.name, d.id
                """).param("org", organization).query((rs, i) -> new TargetDepartmentNode(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class))).list();
    }

    @Override
    public void enqueuePlan(UUID id, UUID actor) {
        var updated = jdbc.sql("""
                update distribution.distributions set state = 'QUEUED', approved_by = :actor, queued_at = now(),
                    state_changed_at = now(), row_version = row_version + 1
                 where id = :id and state = 'PLANNED' and row_version = 0
                """).param("id", id).param("actor", actor).update();
        // Only a real transition is recorded (review P3-3).
        if (updated > 0) transition(id, "PLANNED", "QUEUED", actor);
    }

    private void transition(UUID id, String previous, String next, UUID actor) {
        jdbc.sql("""
                insert into distribution.distribution_state_transitions (distribution_id, from_state, to_state, actor_id)
                values (:id, :previous, :next, :actor)
                """).param("id", id).param("previous", previous).param("next", next).param("actor", actor).update();
    }

    @Override
    public Optional<LockedDistribution> lock(UUID organization, UUID id) {
        return jdbc.sql("""
                select d.version_id, d.state, d.row_version from distribution.distributions d
                  join knowledge.knowledge_versions v on v.id = d.version_id
                  join knowledge.knowledge k on k.id = v.knowledge_id
                  join knowledge.index_revisions i on i.id = k.active_index_revision_id and i.version_id = v.id
                 where d.id = :id and k.organization_id = :org and v.state = 'PUBLISHED'
                   and k.active_version_id = v.id and i.ready and i.superseded_at is null
                   and (v.effective_from is null or v.effective_from <= now())
                   and (v.expires_at is null or v.expires_at > now())
                 for update of d for share of v, k, i
                """).param("id", id).param("org", organization).query((row, index) ->
                new LockedDistribution(row.getObject(1, UUID.class), row.getString(2), row.getLong(3))).optional();
    }

    @Override
    public boolean canRetry(UUID id) {
        return jdbc.sql("""
                select exists (select 1 from distribution.distribution_deliveries
                    where distribution_id = :id and state = 'FAILED')
                    and not exists (select 1 from ops.outbox where aggregate_id = :id
                        and event_type = 'DistributionRedeliveryRequested'
                        and state in ('PENDING','RUNNING','RETRY_WAIT'))
                """).param("id", id).query(Boolean.class).single();
    }

    @Override
    public void bumpRevision(UUID id, long revision) {
        jdbc.sql("""
                update distribution.distributions set row_version = row_version + 1
                 where id = :id and row_version = :revision
                """).param("id", id).param("revision", revision).update();
    }

    @Override
    public Optional<UUID> lockReceipt(SessionContext session, UUID id) {
        return jdbc.sql("""
                select d.version_id from distribution.distributions d
                  join distribution.receipts r on r.distribution_id = d.id and r.version_id = d.version_id
                  join distribution.receipt_bases b on b.distribution_id = r.distribution_id and b.user_id = r.user_id
                  join knowledge.knowledge_versions v on v.id = d.version_id
                  join knowledge.knowledge k on k.id = v.knowledge_id
                  join knowledge.index_revisions i on i.id = k.active_index_revision_id and i.version_id = v.id
                 where d.id = :id and k.organization_id = :org and r.user_id = :actor
                   and b.assignment_id = :assignment and b.revoked_at is null
                   and d.state in ('DELIVERED','PARTIAL_FAILED') and v.state = 'PUBLISHED'
                   and k.active_version_id = v.id and i.ready and i.superseded_at is null
                   and (v.effective_from is null or v.effective_from <= now())
                   and (v.expires_at is null or v.expires_at > now())
                 for update of r for share of d, b, k, v, i
                """).param("id", id).param("org", session.organizationId()).param("actor", session.accountId())
                .param("assignment", session.assignmentId()).query(UUID.class).optional();
    }

    @Override
    public OffsetDateTime acknowledge(UUID id, UUID account) {
        return jdbc.sql("""
                update distribution.receipts set acknowledged_at = coalesce(acknowledged_at, now())
                 where distribution_id = :id and user_id = :actor returning acknowledged_at
                """).param("id", id).param("actor", account).query(OffsetDateTime.class).single();
    }

    @Override
    public void withdrawVersion(UUID organization, UUID version, UUID actor) {
        jdbc.sql("""
                with previous as (
                    select d.id, d.state from distribution.distributions d
                      join knowledge.knowledge_versions v on v.id = d.version_id
                      join knowledge.knowledge k on k.id = v.knowledge_id
                     where d.version_id = :version and k.organization_id = :org
                       and d.state not in ('CANCELLED','WITHDRAWN','SUPERSEDED')
                     for update of d
                ), changed as (
                    update distribution.distributions d set state =
                        case when p.state = 'PLANNED' then 'CANCELLED' else 'WITHDRAWN' end,
                        state_changed_at = now(), row_version = d.row_version + 1
                      from previous p where d.id = p.id returning d.id, p.state as previous_state, d.state
                )
                insert into distribution.distribution_state_transitions (distribution_id, from_state, to_state, actor_id)
                select id, previous_state, state, :actor from changed
                """).param("version", version).param("org", organization).param("actor", actor).update();
        jdbc.sql("""
                update distribution.distribution_targets t set active = false
                  from distribution.distributions d, knowledge.knowledge_versions v, knowledge.knowledge k
                 where t.distribution_id = d.id and d.version_id = v.id and v.knowledge_id = k.id
                   and v.id = :version and k.organization_id = :org and d.state in ('CANCELLED','WITHDRAWN')
                """).param("version", version).param("org", organization).update();
    }

    @Override
    public List<TargetDepartment> expand(UUID organization, List<UUID> roots, boolean descendants, List<UUID> excluded) {
        return jdbc.sql("""
                with recursive tree(id) as (
                    select d.id from iam.departments d where d.organization_id = :org and d.id in (:roots)
                    union
                    select c.id from iam.departments c join tree on c.parent_id = tree.id
                     where :descendants and c.organization_id = :org
                ), removed(id) as (
                    select d.id from iam.departments d where d.organization_id = :org and d.id in (:excluded)
                    union
                    select c.id from iam.departments c join removed on c.parent_id = removed.id where c.organization_id = :org
                )
                select d.id, d.name from iam.departments d
                 where d.id in (select id from tree) and d.id not in (select id from removed)
                   and d.active and d.valid_from <= now() and (d.valid_to is null or d.valid_to > now())
                 order by d.name, d.id
                """).param("org", organization).param("roots", roots).param("descendants", descendants)
                .param("excluded", excluded.isEmpty() ? List.of(new UUID(0, 0)) : excluded)
                .query((rs, i) -> new TargetDepartment(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public List<Member> members(UUID organization, List<UUID> departments) {
        return jdbc.sql("""
                select u.id, e.id, e.employee_no, u.display_name, a.id, a.department_id, e.clearance_level
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id and e.organization_id = a.organization_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                  join iam.persons p on p.id = e.person_id and p.status = 'ACTIVE'
                 where a.organization_id = :org and a.department_id in (:departments)
                   and u.active and u.deactivated_at is null and a.status = 'ACTIVE' and e.status = 'ACTIVE'
                   and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
                   and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                 order by u.id, a.id
                """).param("org", organization).param("departments", departments)
                .query((r, i) -> new Member(new SessionContext(organization, r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class), r.getString(3), r.getString(4), r.getObject(5, UUID.class), 0),
                        r.getObject(6, UUID.class), r.getObject(7, Integer.class))).list();
    }

    @Override
    public Optional<Integer> versionClassification(UUID organization, UUID version) {
        return jdbc.sql("""
                select p.classification_level from iam.resource_policies p
                  join knowledge.knowledge_versions v on v.id = p.resource_id
                 where p.organization_id = :org and p.resource_id = :version and v.state = 'PUBLISHED'
                """).param("org", organization).param("version", version).query(Integer.class).optional();
    }
}
