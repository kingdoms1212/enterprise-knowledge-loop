// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.distribution.dao;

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
class DistributionDeliveryDaoImpl extends BaseDao<DistributionSummary> implements DistributionDeliveryDao {
    private static final String READY = """
            from ops.outbox o
            join distribution.distributions d on d.id = o.aggregate_id and d.row_version = o.aggregate_revision
            join knowledge.knowledge_versions v on v.id = d.version_id
            join knowledge.knowledge k on k.id = v.knowledge_id and k.active_version_id = v.id
            join knowledge.index_revisions i on i.id = k.active_index_revision_id and i.version_id = v.id
            join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
            where o.aggregate_type = 'DISTRIBUTION' and o.event_type in ('DistributionRequested', 'DistributionRedeliveryRequested')
              and o.state in ('PENDING', 'RETRY_WAIT') and o.available_at <= now()
              and d.audience_policy = 'READABLE_ONLY'
              and ((o.event_type = 'DistributionRequested' and d.state = 'QUEUED')
                or (o.event_type = 'DistributionRedeliveryRequested' and d.state in ('FAILED','PARTIAL_FAILED')))
              and v.state = 'PUBLISHED' and i.ready and i.superseded_at is null and not p.blocked
              and p.policy_revision = i.policy_revision and p.effective_policy_hash = i.effective_policy_hash
              and (v.effective_from is null or v.effective_from <= statement_timestamp())
              and (v.expires_at is null or v.expires_at > statement_timestamp())
            """;
    private final JdbcClient jdbc;

    DistributionDeliveryDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("distribution.distributions", DistributionSummary.class).secured("version_id"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Work> nextReady() {
        return jdbc.sql("select o.event_id, d.id, v.id, k.organization_id, d.state " + READY
                + " order by o.available_at, o.created_at, o.event_id limit 1").query((r, index) -> new Work(
                r.getObject(1, UUID.class), r.getObject(2, UUID.class),
                r.getObject(3, UUID.class), r.getObject(4, UUID.class), r.getString(5))).optional();
    }

    @Override
    public boolean lockReady(Work work) {
        return jdbc.sql("select o.event_id " + READY + """
                and o.event_id = :event for update of o, d skip locked
                """).param("event", work.eventId()).query(UUID.class).optional().isPresent();
    }

    @Override
    public List<Recipient> candidates(Work work) {
        return jdbc.sql("""
                with recursive tree(id, deep) as (
                    select t.department_id, t.include_descendants from distribution.distribution_targets t
                     where t.distribution_id = :id and t.active and not t.excluded
                    union
                    select c.id, true from iam.departments c join tree on c.parent_id = tree.id
                     where tree.deep and c.organization_id = :org
                ), removed(id) as (
                    select t.department_id from distribution.distribution_targets t
                     where t.distribution_id = :id and t.active and t.excluded
                    union
                    select c.id from iam.departments c join removed on c.parent_id = removed.id where c.organization_id = :org
                ), targets(department_id) as (
                    select distinct tree.id from tree join iam.departments d on d.id = tree.id
                     where tree.id not in (select id from removed) and d.active and d.valid_from <= now()
                       and (d.valid_to is null or d.valid_to > now())
                )
                select distinct on (u.id, a.id) u.id, e.id, e.employee_no, u.display_name, a.id, a.department_id,
                       a.assignment_type
                from targets t
                join iam.assignments a on a.department_id = t.department_id and a.organization_id = :org
                join iam.employments e on e.id = a.employment_id and e.organization_id = a.organization_id
                join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                join iam.persons p on p.id = e.person_id and p.status = 'ACTIVE'
                where u.active and u.deactivated_at is null and a.status = 'ACTIVE' and e.status = 'ACTIVE'
                  and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
                  and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                  and (:initial or exists (select 1 from distribution.distribution_deliveries pending
                        where pending.distribution_id = :id and pending.user_id = u.id and pending.state = 'FAILED'))
                order by u.id, a.id
                """).param("id", work.distributionId()).param("org", work.organizationId())
                .param("initial", "QUEUED".equals(work.previousState())).query((r, index) -> new Recipient(new SessionContext(work.organizationId(), r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class), r.getString(3), r.getString(4), r.getObject(5, UUID.class), 0),
                        r.getObject(6, UUID.class), r.getString(7))).list();
    }

    @Override
    public void deliver(Work work, Recipient recipient) {
        var user = recipient.context().accountId();
        jdbc.sql("""
                insert into distribution.receipts (distribution_id, user_id, department_id, version_id)
                values (:id, :user, :department, :version) on conflict (version_id, user_id) do nothing
                """).param("id", work.distributionId()).param("user", user)
                .param("department", recipient.departmentId()).param("version", work.versionId()).update();
        jdbc.sql("""
                insert into distribution.receipt_bases
                    (distribution_id, user_id, assignment_id, department_id, assignment_type)
                select distribution_id, user_id, :assignment, :department, :type
                from distribution.receipts where version_id = :version and user_id = :user
                on conflict do nothing
                """).param("version", work.versionId()).param("user", user)
                .param("assignment", recipient.context().assignmentId()).param("department", recipient.departmentId())
                .param("type", recipient.assignmentType()).update();
        jdbc.sql("""
                insert into distribution.distribution_deliveries (distribution_id, user_id, department_id, state, attempts)
                values (:id, :user, :department, 'DELIVERED', 1)
                on conflict (distribution_id, user_id) do update set
                    state = 'DELIVERED', last_error = null, attempts = distribution.distribution_deliveries.attempts + 1,
                    updated_at = now(), row_version = distribution.distribution_deliveries.row_version + 1
                where distribution.distribution_deliveries.state <> 'DELIVERED'
                """).param("id", work.distributionId()).param("user", user)
                .param("department", recipient.departmentId()).update();
    }

    @Override
    public void finish(Work work) {
        var state = jdbc.sql("""
                select case when count(*) filter (where state = 'FAILED') = 0 then 'DELIVERED'
                     when count(*) filter (where state = 'DELIVERED') = 0 then 'FAILED' else 'PARTIAL_FAILED' end
                  from distribution.distribution_deliveries where distribution_id = :id
                """).param("id", work.distributionId()).query(String.class).single();
        jdbc.sql("""
                update distribution.distributions set state = :state, state_changed_at = now(),
                    delivered_at = case when :state = 'FAILED' then null else coalesce(delivered_at, now()) end,
                    row_version = row_version + 1 where id = :id
                """).param("id", work.distributionId()).param("state", state).update();
        if (!state.equals(work.previousState())) {
            jdbc.sql("""
                    insert into distribution.distribution_state_transitions (distribution_id, from_state, to_state)
                    values (:id, :previous, :state)
                    """).param("id", work.distributionId()).param("previous", work.previousState())
                    .param("state", state).update();
        }
        jdbc.sql("""
                update ops.outbox set state = 'SUCCEEDED', attempts = attempts + 1, finished_at = now() where event_id = :event
                """).param("event", work.eventId()).update();
    }

    @Override
    public void failRecipient(Work work, Recipient recipient, String error) {
        jdbc.sql("""
                insert into distribution.distribution_deliveries
                    (distribution_id, user_id, department_id, state, attempts, last_error)
                values (:id, :user, :department, 'FAILED', 1, :error)
                on conflict (distribution_id, user_id) do update set state = 'FAILED', last_error = excluded.last_error,
                    attempts = distribution.distribution_deliveries.attempts + 1, updated_at = now(),
                    row_version = distribution.distribution_deliveries.row_version + 1
                where distribution.distribution_deliveries.state <> 'DELIVERED'
                """).param("id", work.distributionId()).param("user", recipient.context().accountId())
                .param("department", recipient.departmentId()).param("error", error).update();
    }

    @Override
    public void failWork(Work work, String code) {
        jdbc.sql("""
                update ops.outbox set attempts = attempts + 1, last_error_code = :code,
                    state = case when attempts + 1 >= max_attempts then 'FAILED' else 'RETRY_WAIT' end,
                    finished_at = case when attempts + 1 >= max_attempts then now() end,
                    available_at = now() + make_interval(secs => least(300, power(2, least(attempts + 1, 8))::int))
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT')
                """).param("event", work.eventId()).param("code", code).update();
    }
}
