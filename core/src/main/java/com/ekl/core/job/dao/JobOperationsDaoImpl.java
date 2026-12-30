// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.job.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.job.JobOperations;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.job.JobSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JobOperationsDaoImpl extends BaseDao<JobSummary> implements JobOperationsDao {
    private static final String JOBS = """
            select o.event_id, r.id, r.resource_type, o.event_type, o.state, o.attempts, o.last_error_code,
                   o.created_at, (o.payload ->> 'version_id')::uuid, o.aggregate_type
              from ops.outbox o
              left join distribution.distributions d on o.aggregate_type = 'DISTRIBUTION' and d.id = o.aggregate_id
              join iam.secured_resources r on r.id = coalesce(d.version_id, o.aggregate_id)
                and r.resource_type = case when d.id is null then o.aggregate_type else 'KNOWLEDGE_VERSION' end
             where r.organization_id = :org
            """;
    private final JdbcClient jdbc;

    JobOperationsDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.outbox", JobSummary.class).open().organization(null).id("event_id").version(null));
        this.jdbc = jdbc;
    }

    @Override
    public List<JobOperations.Job> recent(UUID organization) {
        return jdbc.sql(JOBS + " order by o.created_at desc, o.event_id desc limit 100")
                .param("org", organization).query(this::map).list();
    }

    @Override
    public Optional<JobOperations.Job> find(UUID organization, UUID id, boolean lock) {
        return jdbc.sql(JOBS + " and o.event_id = :id" + (lock ? " for update of o" : ""))
                .param("org", organization).param("id", id).query(this::map).optional();
    }

    @Override
    public List<JobOperations.Distribution> distributions(UUID organization) {
        return jdbc.sql("""
                select d.id, d.version_id, d.state, d.trigger, d.created_at,
                       (select count(*) from distribution.distribution_deliveries l where l.distribution_id = d.id
                         and l.state = 'DELIVERED') as delivered,
                       (select count(*) from distribution.distribution_deliveries l where l.distribution_id = d.id
                         and l.state = 'FAILED') as failed,
                       (select count(*) from distribution.receipts r where r.distribution_id = d.id
                         and r.acknowledged_at is not null) as acknowledged
                  from distribution.distributions d
                  join iam.secured_resources v on v.id = d.version_id and v.resource_type = 'KNOWLEDGE_VERSION'
                 where v.organization_id = :org order by d.created_at desc, d.id desc limit 100
                """).param("org", organization).query((rs, index) -> new JobOperations.Distribution(
                        rs.getObject("id", UUID.class), rs.getObject("version_id", UUID.class), rs.getString("state"),
                        rs.getString("trigger"), rs.getInt("delivered"), rs.getInt("failed"), rs.getInt("acknowledged"),
                        rs.getObject("created_at", OffsetDateTime.class))).list();
    }

    @Override
    public boolean resetSource(JobOperations.Job job) {
        return switch (job.aggregateType() + "/" + job.event()) {
            case "DOCUMENT/ParseRequested" -> jdbc.sql("""
                    update intake.document_versions v set parse_status = 'PENDING', parse_result = null
                      from intake.documents d where d.id = :resource and d.current_version_id = :version
                       and d.disposed_at is null and v.id = d.current_version_id and v.parse_status = 'FAILED'
                    """).param("resource", job.resourceId()).param("version", job.version()).update() == 1;
            case "DOCUMENT/IndexRequested", "DOCUMENT/PipelineDocumentReindex", "DOCUMENT/CandidateDocumentIndex" -> jdbc.sql("""
                    select exists (select 1 from intake.documents
                     where id = :resource and disposed_at is null and published_version_id = :version)
                    """).param("resource", job.resourceId()).param("version", job.version()).query(Boolean.class).single();
            case "KNOWLEDGE_VERSION/KnowledgeIndexRequested", "KNOWLEDGE_VERSION/PipelineKnowledgeReindex",
                 "KNOWLEDGE_VERSION/CandidateKnowledgeIndex" -> jdbc.sql("""
                    select exists (select 1 from knowledge.knowledge_versions
                     where id = :resource and state = 'PUBLISHED')
                    """).param("resource", job.resourceId()).query(Boolean.class).single();
            case "DISTRIBUTION/DistributionRequested", "DISTRIBUTION/DistributionRedeliveryRequested" -> jdbc.sql("""
                    select exists (select 1 from distribution.distributions
                     where id = (select aggregate_id from ops.outbox where event_id = :event)
                       and state in ('QUEUED', 'FAILED', 'PARTIAL_FAILED'))
                    """).param("event", job.id()).query(Boolean.class).single();
            case "ISSUE/KnowledgeDraftRequested" -> jdbc.sql("""
                    select exists (select 1 from casework.issues c where c.id = :resource and c.state = 'CLOSED'
                       and c.knowledge_requested
                       and not exists (select 1 from knowledge.issue_draft_origins o where o.issue_id = c.id))
                    """).param("resource", job.resourceId()).query(Boolean.class).single();
            case "ISSUE/VoiceIntakeRequested" -> jdbc.sql("""
                    update casework.issues set pii_status = 'PENDING', state = 'RECEIVED',
                      row_version = row_version + 1 where id = :resource and state = 'QUARANTINED'
                      and pii_status = 'FAILED'
                    """).param("resource", job.resourceId()).update() == 1;
            default -> false;
        };
    }

    @Override
    public void requeue(SessionContext session, UUID id, String reason) {
        jdbc.sql("""
                update ops.outbox set state = 'PENDING', available_at = now(), attempts = 0,
                    lease_owner = null, lease_until = null, finished_at = null, last_error_code = null
                 where event_id = :id
                """).param("id", id).update();
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                    decision, reason_code, after_meta)
                values (:org, :actor, 'RETRY_JOB', 'OUTBOX', :id, 'ALLOW', 'MANUAL_RETRY',
                    jsonb_build_object('reason', cast(:reason as text)))
                """).param("org", session.organizationId()).param("actor", session.accountId())
                .param("id", id).param("reason", reason).update();
    }

    private JobOperations.Job map(ResultSet rs, int index) throws SQLException {
        return new JobOperations.Job(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7),
                rs.getObject(8, OffsetDateTime.class), rs.getObject(9, UUID.class), rs.getString(10));
    }
}
