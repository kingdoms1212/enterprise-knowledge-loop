// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 경보 표의 소유 DAO(문서·사람 조회는 NoReaderQueryDao)
package com.ekl.common.acl.dao;

import com.ekl.common.acl.NoReaderRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.common.acl.NoReaderAlert;
import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.SearchCondition;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** The owner of no-reader alerts ({@code iam.no_reader_alerts}). */
class NoReaderDaoImpl extends BaseDao<NoReaderAlert> implements NoReaderDao {
    private static final String ROW = """
            select n.id, n.resource_id, r.resource_type, p.owner_department_id, d.parent_id, d.name,
                   p.classification_level, n.detected_by, n.detected_at
              from iam.no_reader_alerts n
              join iam.secured_resources r on r.id = n.resource_id
              join iam.resource_policies p on p.resource_id = n.resource_id
              left join iam.departments d on d.id = p.owner_department_id
             where n.organization_id = :org and n.state = 'OPEN'
            """;
    private final JdbcClient jdbc;

    NoReaderDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.no_reader_alerts", NoReaderAlert.class).open().version(null));
        this.jdbc = jdbc;
    }

    @Override
    public boolean tryDailyLock(UUID organization) {
        return jdbc.sql("select pg_try_advisory_xact_lock(hashtextextended(cast(:org as text) || ':no-reader', 0))")
                .param("org", organization).query(Boolean.class).single();
    }

    @Override
    public boolean openAlert(UUID organization, UUID resource) {
        return countBySearch(ReadAccess.organization(organization), Query.<NoReaderAlert>all()
                .where(SearchCondition.equalTo("resource_id", resource))
                .where(SearchCondition.equalTo("state", "OPEN"))) > 0;
    }

    @Override
    public void open(UUID organization, UUID resource, String detectedBy, UUID sourceEvent) {
        jdbc.sql("""
                insert into iam.no_reader_alerts (organization_id, resource_id, detected_by, source_event_id)
                values (:org, :id, :by, :event) on conflict do nothing
                """).param("org", organization).param("id", resource).param("by", detectedBy)
                .param("event", sourceEvent).update();
    }

    @Override
    public void restore(UUID resource) {
        jdbc.sql("""
                update iam.no_reader_alerts set state = 'RESOLVED', resolution = 'READERS_RESTORED', resolved_at = now()
                 where resource_id = :id and state = 'OPEN'
                """).param("id", resource).update();
    }

    @Override
    public List<NoReaderRow> openAlerts(UUID organization) {
        return jdbc.sql(ROW + " order by n.detected_at, n.id limit 200").param("org", organization)
                .query(this::row).list();
    }

    @Override
    public Optional<NoReaderRow> lock(UUID organization, UUID id) {
        return jdbc.sql(ROW + " and n.id = :id for update of n").param("org", organization).param("id", id)
                .query(this::row).optional();
    }

    @Override
    public void resolve(UUID id, String resolution, UUID actor, String note) {
        jdbc.sql("""
                update iam.no_reader_alerts set state = 'RESOLVED', resolution = :resolution, resolved_by = :actor,
                    resolved_at = now(), note = :note
                 where id = :id and state = 'OPEN'
                """).param("resolution", resolution).param("actor", actor).param("note", note).param("id", id).update();
    }

    private NoReaderRow row(ResultSet rs, int i) throws SQLException {
        return new NoReaderRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getObject(7, Integer.class), rs.getString(8), rs.getObject(9, OffsetDateTime.class));
    }
}
