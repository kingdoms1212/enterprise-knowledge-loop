// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 출처 자료·출처 기록 표의 소유 DAO(VOC 행·잠금은 IssueDao, 원문 파일 기록은 BlobDao)
package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IntakeChange;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.issue.SourceDataset;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** The owner of source datasets and the provenance of each received VOC; the VOC itself is written by IssueDao. */
class IssueIntakeDaoImpl extends BaseDao<SourceDataset> implements IssueIntakeDao {
    private final JdbcClient jdbc;

    IssueIntakeDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.source_datasets", SourceDataset.class).open().organization(null).version(null)
                .owns("intake.data_provenance"));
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
    public UUID dataset(UUID organization, String channel, boolean synthetic) {
        var datasetName = synthetic ? "포트폴리오 시연용 가상 VOC " + organization
                : ("CSV".equals(channel) ? "CSV intake " : "Manual intake ") + organization;
        var sourceType = synthetic ? "SYNTHETIC" : "INTERNAL";
        return jdbc.sql("""
                select id from intake.source_datasets where source_type = :type and name = :name limit 1
                """).param("type", sourceType).param("name", datasetName).query(UUID.class).optional()
                .orElseGet(() -> insertReturning(Values.of("source_type", sourceType).and("name", datasetName)
                        .and("license_or_usage_basis", synthetic ? "Synthetic demo data" : "Internal VOC processing")
                        .and("allowed_uses", synthetic ? new String[] {"DEMO", "EVALUATION"} : new String[] {"OPERATIONS"})
                        .and("generation_method", synthetic ? "Authored demo scenario" : null), "id", UUID.class));
    }

    @Override
    public void provenance(UUID dataset, UUID issue, String externalId) {
        jdbc.sql("""
                insert into intake.data_provenance (dataset_id, issue_id, source_record_key, review_status)
                values (:dataset, :voice, :externalId, 'PENDING')
                """).param("dataset", dataset).param("voice", issue).param("externalId", externalId).update();
    }

}
