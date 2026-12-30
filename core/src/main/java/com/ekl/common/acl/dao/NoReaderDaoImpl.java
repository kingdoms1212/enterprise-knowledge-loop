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

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.common.acl.AclPolicy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class NoReaderDaoImpl extends BaseDao<AclPolicy> implements NoReaderDao {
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
        super(jdbc, Table.of("iam.resource_policies", AclPolicy.class).secured("resource_id").id("resource_id"));
        this.jdbc = jdbc;
    }

    @Override
    public boolean tryDailyLock(UUID organization) {
        return jdbc.sql("select pg_try_advisory_xact_lock(hashtextextended(cast(:org as text) || ':no-reader', 0))")
                .param("org", organization).query(Boolean.class).single();
    }

    @Override
    public List<UUID> organizations() {
        return jdbc.sql("select id from iam.organizations order by id").query(UUID.class).list();
    }

    @Override
    public List<UUID> documents(UUID organization) {
        return jdbc.sql("""
                select d.id from intake.documents d join iam.resource_policies p on p.resource_id = d.id
                 where p.organization_id = :org and d.disposed_at is null and not p.blocked
                 order by d.id
                """).param("org", organization).query(UUID.class).list();
    }

    @Override
    public Optional<Integer> classification(UUID organization, UUID resource) {
        return jdbc.sql("""
                select p.classification_level from iam.resource_policies p
                  join intake.documents d on d.id = p.resource_id
                 where p.organization_id = :org and p.resource_id = :id and d.disposed_at is null and not p.blocked
                   and p.classification_level is not null
                """).param("org", organization).param("id", resource).query(Integer.class).optional();
    }

    @Override
    public List<SessionContext> candidateReaders(UUID organization, int classification) {
        return jdbc.sql("""
                select distinct u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id and e.organization_id = a.organization_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                  join iam.departments dep on dep.id = a.department_id
                  join iam.role_bindings rb on rb.assignment_id = a.id and rb.status = 'ACTIVE'
                       and rb.valid_from <= now() and (rb.valid_to is null or rb.valid_to > now())
                  join iam.role_permissions rp on rp.role_id = rb.role_id and rp.permission_code = 'READ'
                 where a.organization_id = :org and u.active and u.deactivated_at is null
                   and a.status = 'ACTIVE' and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
                   and e.status = 'ACTIVE' and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                   and dep.active and e.clearance_level >= :level
                 order by a.id
                """).param("org", organization).param("level", classification)
                .query((rs, i) -> new SessionContext(organization, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), 0L)).list();
    }

    @Override
    public boolean openAlert(UUID resource) {
        return jdbc.sql("select exists (select 1 from iam.no_reader_alerts where resource_id = :id and state = 'OPEN')")
                .param("id", resource).query(Boolean.class).single();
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
    public List<Row> openAlerts(UUID organization) {
        return jdbc.sql(ROW + " order by n.detected_at, n.id limit 200").param("org", organization)
                .query(this::row).list();
    }

    @Override
    public Optional<Row> lock(UUID organization, UUID id) {
        return jdbc.sql(ROW + " and n.id = :id for update of n").param("org", organization).param("id", id)
                .query(this::row).optional();
    }

    @Override
    public boolean disposed(UUID resource) {
        return jdbc.sql("select exists (select 1 from intake.documents where id = :id and disposed_at is not null)")
                .param("id", resource).query(Boolean.class).single();
    }

    @Override
    public void resolve(UUID id, String resolution, UUID actor, String note) {
        jdbc.sql("""
                update iam.no_reader_alerts set state = 'RESOLVED', resolution = :resolution, resolved_by = :actor,
                    resolved_at = now(), note = :note
                 where id = :id and state = 'OPEN'
                """).param("resolution", resolution).param("actor", actor).param("note", note).param("id", id).update();
    }

    @Override
    public Optional<String> title(UUID resource) {
        return jdbc.sql("select title from intake.documents where id = :id").param("id", resource)
                .query(String.class).optional();
    }

    private Row row(ResultSet rs, int i) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getObject(7, Integer.class), rs.getString(8), rs.getObject(9, OffsetDateTime.class));
    }
}
