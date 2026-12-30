// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IntakeChange;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.issue.IssueSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueIntakeDaoImpl extends BaseDao<IssueSummary> implements IssueIntakeDao {
    private final JdbcClient jdbc;

    IssueIntakeDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("casework.issues", IssueSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> primaryDepartment(SessionContext session) {
        return jdbc.sql("""
                select a.department_id from iam.assignments a
                  join iam.departments d on d.id = a.department_id and d.organization_id = a.organization_id
                 where a.employment_id = :employment and a.organization_id = :org
                   and a.assignment_type = 'PRIMARY' and a.status = 'ACTIVE'
                   and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
                   and d.active and d.valid_from <= now() and (d.valid_to is null or d.valid_to > now())
                """).param("employment", session.employmentId()).param("org", session.organizationId())
                .query(UUID.class).optional();
    }

    @Override
    public boolean validCustomer(UUID organization, UUID customer) {
        return jdbc.sql("select id from iam.customers where id = :id and organization_id = :org")
                .param("id", customer).param("org", organization).query(UUID.class).optional().isPresent();
    }

    @Override
    public Optional<UUID> duplicate(UUID organization, byte[] hash, String channel, String externalId) {
        return jdbc.sql("""
                select id from casework.issues where organization_id = :org and
                  (dedup_key = :hash or (channel = :channel and external_id = :externalId))
                order by created_at limit 1
                """).param("org", organization).param("hash", hash).param("channel", channel)
                .param("externalId", externalId).query(UUID.class).optional();
    }

    @Override
    public void create(SessionContext s, UUID id, UUID department, String channel, boolean synthetic, String externalId,
                       byte[] hash, IntakeChange.Intake input, String blob, byte[] blobHash, int size) {
        var datasetName = synthetic ? "포트폴리오 시연용 가상 VOC " + s.organizationId()
                : ("CSV".equals(channel) ? "CSV intake " : "Manual intake ") + s.organizationId();
        var sourceType = synthetic ? "SYNTHETIC" : "INTERNAL";
        var dataset = jdbc.sql("""
                select id from intake.source_datasets where source_type = :type and name = :name limit 1
                """).param("type", sourceType).param("name", datasetName).query(UUID.class).optional()
                .orElseGet(() -> jdbc.sql("""
                insert into intake.source_datasets (source_type, name, license_or_usage_basis, allowed_uses,
                    generation_method)
                values (:type, :name, :basis, :uses, :method)
                returning id
                """).param("type", sourceType).param("name", datasetName)
                .param("basis", synthetic ? "Synthetic demo data" : "Internal VOC processing")
                .param("uses", synthetic ? new String[] {"DEMO", "EVALUATION"} : new String[] {"OPERATIONS"})
                .param("method", synthetic ? "Authored demo scenario" : null).query(UUID.class).single());
        jdbc.sql("""
                insert into intake.blobs (blob_key, sha256, size_bytes, mime, zone, state, created_by)
                values (:blob, :hash, :size, 'text/plain; charset=utf-8', 'RAW_SENSITIVE', 'ACTIVE', :actor)
                """).param("blob", blob).param("hash", blobHash).param("size", size).param("actor", s.accountId()).update();
        jdbc.sql("""
                insert into casework.issues (id, organization_id, title, kind, channel, external_id, dedup_key, raw_blob_key,
                    received_department_id, customer_id, product_code, received_at, urgency_hint, raw_classification,
                    state, pii_status, created_by, dataset_id)
                values (:id, :org, :title, :kind, :channel, :externalId, :hash, :blob, :dept, :customer, :product,
                    :received, :urgency, 3, 'RECEIVED', 'PENDING', :actor, :dataset)
                """).param("id", id).param("org", s.organizationId()).param("title", input.title()).param("kind",
                        "INTERNAL_MANUAL".equals(channel) ? "INTERNAL_PROPOSAL" : "EXTERNAL_VOC")
                .param("channel", channel).param("externalId", externalId).param("hash", hash).param("blob", blob)
                .param("dept", department).param("customer", input.customerId()).param("product", input.productCode())
                .param("received", input.receivedAt()).param("urgency", input.urgency()).param("actor", s.accountId())
                .param("dataset", dataset).update();
        jdbc.sql("""
                insert into intake.data_provenance (dataset_id, issue_id, source_record_key, review_status)
                values (:dataset, :voice, :externalId, 'PENDING')
                """).param("dataset", dataset).param("voice", id).param("externalId", input.externalId()).update();
    }

    @Override
    public Optional<LockedVoice> lock(UUID organization, UUID id) {
        return jdbc.sql("""
                select coalesce(v.clean_title, 'VOC') as title, v.product_code, v.state, v.row_version, p.classification_level, v.received_department_id,
                       a.output_json ->> 'type_suggested', a.output_json ->> 'urgency_suggested',
                       a.output_json ->> 'primary_department_id'
                  from casework.issues v join iam.resource_policies p on p.resource_id = v.id
                  left join lateral (select output_json from casework.ai_analyses where issue_id = v.id
                       and task = 'CLASSIFY' and status = 'SUCCEEDED' and output_json ->> 'mode' <> 'RULE_FALLBACK'
                     order by created_at desc, id desc limit 1) a on true
                 where v.organization_id = :org and v.id = :id and p.classification_level is not null for update of v, p
                """).param("org", organization).param("id", id)
                .query((row, index) -> new LockedVoice(row.getString(1), row.getString(2), row.getString(3),
                        row.getLong(4), row.getInt(5), row.getObject(6, UUID.class), row.getString(7), row.getString(8),
                        row.getString(9))).optional();
    }


}
