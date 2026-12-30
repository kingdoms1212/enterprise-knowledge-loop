// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 허가 표의 소유 DAO(만들기·상태 바꾸기는 Base insertReturning·updateVersioned)
package com.ekl.common.acl.dao;

import com.ekl.common.acl.EmergencyAccessGrantDetail;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import com.ekl.common.acl.EmergencyAccessGrant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** The owner of emergency access grants. The ACL rows of a grant are written by {@link AclRuleDao}. */
class EmergencyAccessDaoImpl extends BaseDao<EmergencyAccessGrant> implements EmergencyAccessDao {
    private static final String GRANT = """
            select g.id, g.resource_id, r.resource_type, d.name, p.owner_department_id, p.classification_level,
                   g.requester_id, u.display_name, g.reason, g.requested_minutes, g.state, g.created_at, g.expires_at,
                   g.decision_reason, g.revoke_reason, g.row_version
              from iam.emergency_access_grants g
              join iam.secured_resources r on r.id = g.resource_id
              join iam.resource_policies p on p.resource_id = g.resource_id
              left join iam.departments d on d.id = p.owner_department_id
              join iam.users u on u.id = g.requester_id
             where g.organization_id = :org
            """;
    private final JdbcClient jdbc;

    EmergencyAccessDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.emergency_access_grants", EmergencyAccessGrant.class).open());
        this.jdbc = jdbc;
    }

    @Override
    public UUID create(UUID organization, UUID resource, UUID requester, String reason, int minutes) {
        return insertReturning(Values.of("organization_id", organization).and("resource_id", resource)
                .and("requester_id", requester).and("reason", reason).and("requested_minutes", minutes), "id", UUID.class);
    }

    @Override
    public Optional<EmergencyAccessGrantDetail> lock(UUID organization, UUID id) {
        return jdbc.sql(GRANT + " and g.id = :id for update of g").param("org", organization).param("id", id)
                .query(this::grant).optional();
    }

    @Override
    public List<EmergencyAccessGrantDetail> list(UUID organization, UUID requester, String state) {
        return jdbc.sql(GRANT + """
                   and (cast(:requester as uuid) is null or g.requester_id = :requester)
                   and (cast(:state as text) is null or g.state = :state)
                 order by (g.state = 'REQUESTED') desc, g.created_at desc, g.id limit 100
                """).param("org", organization).param("requester", requester).param("state", state)
                .query(this::grant).list();
    }

    @Override
    public void approve(EmergencyAccessGrantDetail grant, UUID actor, String reason, OffsetDateTime from, OffsetDateTime until) {
        updateVersioned(grant.id(), grant.rowVersion(), Values.of("state", "APPROVED").and("decided_by", actor)
                .and("decided_at", from).and("decision_reason", reason).and("valid_from", from).and("expires_at", until));
    }

    @Override
    public void reject(EmergencyAccessGrantDetail grant, UUID actor, String reason) {
        updateVersioned(grant.id(), grant.rowVersion(), Values.of("state", "REJECTED").and("decided_by", actor)
                .now("decided_at").and("decision_reason", reason));
    }

    @Override
    public void revoke(EmergencyAccessGrantDetail grant, UUID actor, String reason) {
        updateVersioned(grant.id(), grant.rowVersion(), Values.of("state", "REVOKED").and("revoked_by", actor)
                .now("revoked_at").and("revoke_reason", reason));
    }

    @Override
    public void cancel(EmergencyAccessGrantDetail grant) {
        updateVersioned(grant.id(), grant.rowVersion(), Values.of("state", "CANCELLED"));
    }

    private EmergencyAccessGrantDetail grant(ResultSet rs, int i) throws SQLException {
        return new EmergencyAccessGrantDetail(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getObject(5, UUID.class), rs.getObject(6, Integer.class), rs.getObject(7, UUID.class),
                rs.getString(8), rs.getString(9), rs.getInt(10), rs.getString(11),
                rs.getObject(12, OffsetDateTime.class), rs.getObject(13, OffsetDateTime.class), rs.getString(14),
                rs.getString(15), rs.getLong(16));
    }
}
