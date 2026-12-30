// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 정책 변경 요청·결재 표의 소유 DAO(조회는 PolicyChangeQueryDao, 정책·ACL 쓰기는 AclDao·AclRuleDao)
package com.ekl.common.acl.dao;

import com.ekl.common.acl.PolicyChangeProposal;
import com.ekl.common.acl.PolicyChangeResource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandRules;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import com.ekl.common.acl.PolicyChangeRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
/** The owner of policy change requests and their approvals ({@code iam.policy_change_requests}). */
class PolicyChangeDaoImpl extends BaseDao<PolicyChangeRequest> implements PolicyChangeDao {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    PolicyChangeDaoImpl(JdbcClient jdbc, JsonMapper json) {
        super(jdbc, Table.of("iam.policy_change_requests", PolicyChangeRequest.class).open()
                .owns("iam.policy_change_approvals"));
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public UUID propose(SessionContext session, PolicyChangeResource resource, String type, String hash, String payload, String reason) {
        return jdbc.sql("""
                insert into iam.policy_change_requests (organization_id, target_resource_id, change_type, is_expansion,
                    expected_revision, change_hash, payload, reason, requested_by)
                values (:org, :resource, :type, true, :revision, decode(:hash, 'hex'), cast(:payload as jsonb), :reason, :actor)
                returning id
                """).param("org", session.organizationId()).param("resource", resource.id()).param("type", type)
                .param("revision", resource.revision()).param("hash", hash).param("payload", payload)
                .param("reason", reason).param("actor", session.accountId()).query(UUID.class).single();
    }

    @Override
    public List<PolicyChange.Pending> pending(UUID organization) {
        return jdbc.sql("""
                select id, target_resource_id, change_type, reason, state, row_version, created_at, payload::text
                  from iam.policy_change_requests where organization_id = :org
                   and change_type in ('ACL_RULES','DOCUMENT_MOVE','FOLDER_MOVE')
                 order by (state = 'PENDING') desc, created_at desc, id desc limit 100
                """).param("org", organization).query(this::mapPending).list();
    }

    @Override
    public Optional<PolicyChangeProposal> lockProposal(UUID organization, UUID id) {
        return jdbc.sql("""
                select id, target_resource_id, change_type, change_hash, payload::text, reason, state, row_version, requested_by
                  from iam.policy_change_requests where organization_id = :org and id = :id
                    and change_type in ('ACL_RULES','DOCUMENT_MOVE','FOLDER_MOVE') for update
                """).param("org", organization).param("id", id).query((rs, index) -> new PolicyChangeProposal(
                        rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBytes(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getLong(8), rs.getObject(9, UUID.class))).optional();
    }

    @Override
    public Optional<PolicyChange.Pending> proposalSummary(UUID organization, UUID id) {
        return jdbc.sql("""
                select id, target_resource_id, change_type, reason, state, row_version, created_at, payload::text
                  from iam.policy_change_requests where organization_id = :org and id = :id
                """).param("org", organization).param("id", id).query(this::mapPending).optional();
    }

    private PolicyChange.Pending mapPending(ResultSet rs, int index) throws SQLException {
        var type = rs.getString(3);
        var payload = rs.getString(8);
        return new PolicyChange.Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), type,
                rs.getString(4), rs.getString(5), rs.getLong(6), rs.getObject(7, OffsetDateTime.class),
                "ACL_RULES".equals(type) ? json.readValue(payload, PolicyChange.Edit.class) : null,
                "ACL_RULES".equals(type) ? null : json.readValue(payload, PolicyChange.Move.class));
    }

    @Override
    public void decide(SessionContext session, PolicyChangeProposal request, String state, String reason) {
        if (!"INVALIDATED".equals(state)) {
            jdbc.sql("""
                    insert into iam.policy_change_approvals
                        (request_id, approver_id, approval_kind, change_hash, decision, reason)
                    values (:id, :actor, 'POLICY', :hash, :decision, :reason)
                    """).param("id", request.id()).param("actor", session.accountId()).param("hash", request.hash())
                    .param("decision", "APPLIED".equals(state) ? "APPROVE" : "REJECT").param("reason", reason).update();
        }
        // The request was locked (for update) by lockProposal in this transaction, so its version still holds.
        // A pending request has no applied_at yet, so only an applied one sets it.
        var set = Values.of("state", state);
        updateVersioned(request.id(), request.version(), "APPLIED".equals(state) ? set.now("applied_at") : set);
    }

}
