// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 작업 대기열(ops.outbox)의 유일한 쓰기 DAO. 업무 DAO마다 있던 대기열 SQL을 모음
package com.ekl.common.support.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.common.support.OutboxEvent;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import com.ekl.common.support.OutboxLease;
import com.ekl.common.support.RequestedDraft;

@Repository
class OutboxDaoImpl extends BaseDao<OutboxEvent> implements OutboxDao {
    private static final String LEASE = "120 seconds";
    private final JdbcClient jdbc;

    OutboxDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.outbox", OutboxEvent.class).open().organization(null).id("event_id").version(null));
        this.jdbc = jdbc;
    }

    @Override
    public UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version) {
        // [고유 SQL] 고친 행을 돌려받음(returning)
        return jdbc.sql("""
                insert into ops.outbox (aggregate_type, aggregate_id, aggregate_revision, event_type, payload)
                values (:type, :id, :revision, :event, jsonb_strip_nulls(jsonb_build_object(
                    'actor_id', cast(:actor as uuid), 'version_id', cast(:version as uuid))))
                returning event_id
                """).param("type", aggregateType).param("id", aggregateId).param("revision", revision)
                .param("event", event).param("actor", actor).param("version", version).query(UUID.class).single();
    }

    @Override
    public Optional<DocumentOutboxJob> claim(String eventType) {
        return claim("DOCUMENT", eventType);
    }

    private Optional<DocumentOutboxJob> claim(String aggregateType, String eventType) {
        var lease = UUID.randomUUID();
        // [고유 SQL] 여러 단계(CTE)를 한 문장으로 씀
        return jdbc.sql("""
                with candidate as (
                    select event_id, attempts >= max_attempts as exhausted from ops.outbox
                    where aggregate_type = :aggregateType and event_type = :eventType
                      and ((state in ('PENDING', 'RETRY_WAIT') and available_at <= now())
                        or (state = 'RUNNING' and lease_until <= now()))
                    order by available_at, created_at, event_id
                    limit 1 for update skip locked
                )
                update ops.outbox o set state = 'RUNNING', lease_owner = :lease,
                    lease_until = now() + interval '60 seconds',
                    attempts = case when c.exhausted then o.attempts else o.attempts + 1 end
                from candidate c where o.event_id = c.event_id
                returning o.event_id, o.aggregate_id, (o.payload ->> 'version_id')::uuid, o.attempts,
                          o.max_attempts, c.exhausted, (o.payload ->> 'pipeline_id')::uuid
                """).param("lease", lease.toString()).param("eventType", eventType).param("aggregateType", aggregateType)
                .query((row, index) -> new DocumentOutboxJob(row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), row.getObject(3, UUID.class), lease,
                        row.getInt(4), row.getInt(5), row.getBoolean(6), row.getObject(7, UUID.class))).optional();
    }

    @Override
    public Optional<DocumentOutboxJob> claimKnowledge(String eventType) {
        return claim("KNOWLEDGE_VERSION", eventType);
    }

    @Override
    public boolean lockLease(DocumentOutboxJob job) {
        return jdbc.sql("""
                select event_id from ops.outbox
                where event_id = :id and state = 'RUNNING' and lease_owner = :lease and lease_until > now()
                for update
                """).param("id", job.id()).param("lease", job.lease().toString())
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public void finish(DocumentOutboxJob job, String state, String error) {
        // [고유 SQL] 값이 조건에 따라 달라짐(case)
        jdbc.sql("""
                update ops.outbox set state = :state, last_error_code = :error,
                    lease_owner = null, lease_until = null,
                    finished_at = case when :state = 'RETRY_WAIT' then null else now() end,
                    available_at = case when :state = 'RETRY_WAIT'
                        then now() + make_interval(secs => :delay) else available_at end
                where event_id = :id
                """).param("state", state).param("error", error)
                .param("delay", Math.min(300, 1 << Math.min(job.attempts(), 9)))
                .param("id", job.id()).update();
    }

    /** Locks the job row ({@code for update}); empty when there is none. */
    @Override
    public Optional<OutboxEvent> lock(UUID eventId) {
        return jdbc.sql("""
                select event_id, aggregate_type, aggregate_id, event_type, state, attempts
                  from ops.outbox where event_id = :id for update
                """).param("id", eventId).query(rowMapper()).optional();
    }

    @Override
    public void requeue(UUID eventId) {
        updateWhere(Values.of("state", "PENDING")
                .now("available_at")
                .and("attempts", 0)
                .orNull("lease_owner", null)
                .orNull("lease_until", null)
                .orNull("finished_at", null)
                .orNull("last_error_code", null), Values.of("event_id", eventId));
    }

    @Override
    public Optional<OutboxLease> claimVoiceIntake() {
        var lease = UUID.randomUUID();
        // [고유 SQL] 여러 단계(CTE)를 한 문장으로 씀
        return jdbc.sql("""
                with candidate as (
                    select event_id from ops.outbox
                     where aggregate_type = 'ISSUE' and event_type = 'VoiceIntakeRequested'
                       and ((state in ('PENDING', 'RETRY_WAIT') and available_at <= now())
                         or (state = 'RUNNING' and lease_until <= now()))
                     order by available_at, created_at, event_id limit 1 for update skip locked
                )
                update ops.outbox o set state = 'RUNNING', lease_owner = :lease,
                       lease_until = now() + cast(:duration as interval), attempts = least(o.attempts + 1, o.max_attempts)
                  from candidate c where o.event_id = c.event_id
                returning o.event_id, o.aggregate_id, o.attempts, o.max_attempts
                """).param("lease", lease.toString()).param("duration", LEASE)
                .query((rs, i) -> new OutboxLease(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), lease,
                        rs.getInt(3), rs.getInt(4))).optional();
    }

    @Override
    public boolean lockVoiceLease(OutboxLease event) {
        return jdbc.sql("""
                select event_id from ops.outbox
                 where event_id = :id and state = 'RUNNING' and lease_owner = :lease and lease_until > now()
                 for update
                """).param("id", event.id()).param("lease", event.lease().toString())
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public void finishVoiceIntake(OutboxLease event, String status, String error) {
        updateWhere(Values.of("state", status)
                .and("last_error_code", error)
                .orNull("lease_owner", null)
                .orNull("lease_until", null)
                .now("finished_at"), Values.of("event_id", event.id()));
    }

    @Override
    public void retryVoiceIntakeLater(OutboxLease event, String error) {
        // [고유 SQL] SQL 함수로 값을 계산
        jdbc.sql("""
                update ops.outbox set state = 'RETRY_WAIT', last_error_code = :error, lease_owner = null,
                    lease_until = null, available_at = now() + make_interval(secs => :delay)
                 where event_id = :id
                """).param("id", event.id()).param("error", error)
                .param("delay", Math.min(300, 15 << Math.min(event.attempts(), 4))).update();
    }

    @Override
    public Optional<RequestedDraft> claimKnowledgeDraft() {
        var lease = UUID.randomUUID();
        // [고유 SQL] 여러 단계(CTE)를 한 문장으로 씀
        return jdbc.sql("""
                with candidate as (
                    select event_id from ops.outbox
                     where aggregate_type = 'ISSUE' and event_type = 'KnowledgeDraftRequested'
                       and ((state in ('PENDING', 'RETRY_WAIT') and available_at <= now())
                         or (state = 'RUNNING' and lease_until <= now()))
                     order by available_at, created_at, event_id limit 1 for update skip locked
                )
                update ops.outbox o set state = 'RUNNING', lease_owner = :lease,
                       lease_until = now() + cast(:duration as interval), attempts = least(o.attempts + 1, o.max_attempts)
                  from candidate c where o.event_id = c.event_id
                returning o.event_id, o.aggregate_id, o.attempts
                """).param("lease", lease.toString()).param("duration", LEASE)
                .query((r, i) -> new RequestedDraft(r.getObject(1, UUID.class), r.getObject(2, UUID.class), lease,
                        r.getInt(3))).optional();
    }

    @Override
    public boolean lockKnowledgeDraftLease(RequestedDraft request) {
        return jdbc.sql("""
                select event_id from ops.outbox
                 where event_id = :id and state = 'RUNNING' and lease_owner = :lease and lease_until > now()
                 for update
                """).param("id", request.event()).param("lease", request.lease().toString())
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public void finishKnowledgeDraft(UUID event) {
        // [고유 SQL] 같음이 아닌 조건(목록·범위·부정)
        jdbc.sql("""
                update ops.outbox set state = 'SUCCEEDED', finished_at = now(), last_error_code = null,
                    lease_owner = null, lease_until = null
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT', 'RUNNING')
                """).param("event", event).update();
    }

    @Override
    public void failKnowledgeDraft(UUID event, String code) {
        // [고유 SQL] 값이 조건에 따라 달라짐(case)
        jdbc.sql("""
                update ops.outbox set last_error_code = :code, lease_owner = null, lease_until = null,
                    state = case when attempts >= max_attempts then 'FAILED' else 'RETRY_WAIT' end,
                    finished_at = case when attempts >= max_attempts then now() end,
                    available_at = now() + make_interval(secs => least(300, power(2, least(attempts, 8))::int))
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT', 'RUNNING')
                """).param("event", event).param("code", code).update();
    }

    @Override
    public void completeKnowledgeDraftRequests(UUID id) {
        // [고유 SQL] 같음이 아닌 조건(목록·범위·부정)
        jdbc.sql("""
                update ops.outbox set state = 'SUCCEEDED', finished_at = now(), last_error_code = null
                 where aggregate_id = :id and aggregate_type = 'ISSUE' and event_type = 'KnowledgeDraftRequested'
                   and state in ('PENDING', 'FAILED', 'RETRY_WAIT')
                """).param("id", id).update();
    }

    @Override
    public void succeedDistribution(UUID event) {
        updateWhere(Values.of("state", "SUCCEEDED")
                .increment("attempts")
                .now("finished_at"), Values.of("event_id", event));
    }

    @Override
    public void failDistribution(UUID event, String code) {
        // [고유 SQL] 값이 조건에 따라 달라짐(case)
        jdbc.sql("""
                update ops.outbox set attempts = attempts + 1, last_error_code = :code,
                    state = case when attempts + 1 >= max_attempts then 'FAILED' else 'RETRY_WAIT' end,
                    finished_at = case when attempts + 1 >= max_attempts then now() end,
                    available_at = now() + make_interval(secs => least(300, power(2, least(attempts + 1, 8))::int))
                 where event_id = :event and state in ('PENDING', 'RETRY_WAIT')
                """).param("event", event).param("code", code).update();
    }

    @Override
    public void enqueuePipelineReindex(SessionContext session) {
        // Content whose active revision already comes from the active pipeline and still matches (adopted from a
        // candidate index) needs no reindex.
        // [고유 SQL] 여러 단계(CTE)를 한 문장으로 씀
        jdbc.sql("""
                with published as (
                    select 'DOCUMENT' as kind, r.id as resource, d.published_version_id as version, 'PipelineDocumentReindex' as event
                      from iam.secured_resources r join intake.documents d on d.id = r.id
                     where r.organization_id = :org and d.disposed_at is null and d.published_version_id is not null
                       and not exists (select 1 from knowledge.index_revisions i
                                         join iam.resource_policies p on p.resource_id = d.id
                                         join ops.active_pipeline a on a.organization_id = r.organization_id
                                        where i.id = d.active_index_revision_id and i.pipeline_version_id = a.pipeline_version_id
                                          and i.document_version_id = d.published_version_id
                                          and i.policy_revision = p.policy_revision)
                    union all
                    select 'KNOWLEDGE_VERSION', r.id, r.id, 'PipelineKnowledgeReindex'
                      from iam.secured_resources r join knowledge.knowledge_versions v on v.id = r.id
                     where r.organization_id = :org and v.state = 'PUBLISHED'
                       and not exists (select 1 from knowledge.knowledge k
                                         join knowledge.index_revisions i on i.id = k.active_index_revision_id
                                         join iam.resource_policies p on p.resource_id = v.id
                                         join ops.active_pipeline a on a.organization_id = r.organization_id
                                        where k.active_version_id = v.id and i.version_id = v.id
                                          and i.pipeline_version_id = a.pipeline_version_id
                                          and i.policy_revision = p.policy_revision)
                )
                insert into ops.outbox (aggregate_type, aggregate_id, aggregate_revision, event_type, payload)
                select p.kind, p.resource, coalesce((select max(o.aggregate_revision) from ops.outbox o
                  where o.aggregate_type = p.kind and o.aggregate_id = p.resource and o.event_type = p.event), -1) + 1,
                  p.event, jsonb_build_object('version_id', p.version, 'actor_id', cast(:actor as uuid))
                from published p on conflict do nothing
                """).param("org", session.organizationId()).param("actor", session.accountId()).update();
    }

    @Override
    public void enqueueCandidateIndex(SessionContext session, UUID version) {
        // What the active index serves today; the candidate must cover the same content (see EvaluationQueryDao.coverage).
        // [고유 SQL] 여러 단계(CTE)를 한 문장으로 씀
        jdbc.sql("""
                with published as (
                    select 'DOCUMENT' as kind, r.id as resource, d.published_version_id as version, 'CandidateDocumentIndex' as event
                      from iam.secured_resources r join intake.documents d on d.id = r.id
                     where r.organization_id = :org and d.disposed_at is null and d.published_version_id is not null
                       and d.active_index_revision_id is not null
                    union all
                    select 'KNOWLEDGE_VERSION', r.id, r.id, 'CandidateKnowledgeIndex'
                      from iam.secured_resources r join knowledge.knowledge_versions v on v.id = r.id
                      join knowledge.knowledge k on k.active_version_id = v.id
                     where r.organization_id = :org and v.state = 'PUBLISHED' and k.active_index_revision_id is not null
                )
                insert into ops.outbox (aggregate_type, aggregate_id, aggregate_revision, event_type, payload)
                select p.kind, p.resource, coalesce((select max(o.aggregate_revision) from ops.outbox o
                  where o.aggregate_type = p.kind and o.aggregate_id = p.resource and o.event_type = p.event), -1) + 1,
                  p.event, jsonb_build_object('version_id', p.version, 'pipeline_id', cast(:pipeline as uuid),
                                              'actor_id', cast(:actor as uuid))
                from published p on conflict do nothing
                """).param("org", session.organizationId()).param("actor", session.accountId()).param("pipeline", version)
                .update();
    }
}
