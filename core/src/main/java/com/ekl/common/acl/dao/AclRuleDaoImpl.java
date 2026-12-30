// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 정책 등록·정책 변경·긴급 접근에 나뉘어 있던 ACL 쓰기를 모음
package com.ekl.common.acl.dao;

import com.ekl.common.acl.EmergencyAccessEntry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.AclRuleSet;
import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.blo.CommandRules;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.QueryPage;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.SearchCondition;
import com.ekl.framework.dao.Table;
import com.ekl.framework.session.SessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class AclRuleDaoImpl extends BaseDao<AclRuleSet> implements AclRuleDao {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    AclRuleDaoImpl(JdbcClient jdbc, JsonMapper json) {
        super(jdbc, Table.of("iam.acls", AclRuleSet.class).open().version(null).owns("iam.aces"));
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public UUID store(UUID organization, UUID actor, String canonical, byte[] hash) {
        jdbc.sql("""
                insert into iam.acls (organization_id, canonical_hash, canonical_json, policy_version, created_by)
                values (:org, :hash, cast(:canonical as jsonb), 1, :actor)
                on conflict (organization_id, canonical_hash) do nothing
                """).param("org", organization).param("hash", hash).param("canonical", canonical)
                .param("actor", actor).update();
        return findBySearch(ReadAccess.organization(organization), Query.<AclRuleSet>all()
                .where(SearchCondition.equalTo("canonical_hash", hash)).page(QueryPage.first(1)))
                .getFirst().id();
    }

    @Override
    public void addRule(UUID acl, UUID principal, String action, String effect, UUID actor) {
        jdbc.sql("""
                insert into iam.aces (acl_id, principal_id, action, effect, valid_from, created_by)
                values (:acl, :principal, :action, :effect, timestamp with time zone '1970-01-01 00:00:00+00', :actor)
                on conflict do nothing
                """).param("acl", acl).param("principal", principal).param("action", action)
                .param("effect", effect).param("actor", actor).update();
    }

    @Override
    public UUID writeAcl(SessionContext session, List<PolicyChange.Rule> rules) {
        var canonical = json.writeValueAsString(rules);
        var id = store(session.organizationId(), session.accountId(), canonical,
                CommandRules.digest("ACL-EDIT-v1", canonical));
        for (var entry : rules) {
            jdbc.sql("""
                    insert into iam.aces (acl_id, principal_id, action, effect, valid_from, expires_at, created_by)
                    values (:acl, :principal, :action, :effect, :from, :until, :actor) on conflict do nothing
                    """).param("acl", id).param("principal", entry.principalId()).param("action", entry.action())
                    .param("effect", entry.effect()).param("from", entry.validFrom()).param("until", entry.expiresAt())
                    .param("actor", session.accountId()).update();
        }
        return id;
    }

    @Override
    public UUID writeEmergencyAcl(UUID organization, UUID actor, List<EmergencyAccessEntry> entries) {
        var canonical = json.writeValueAsString(entries);
        var id = store(organization, actor, canonical, CommandRules.digest("ACL-EMERGENCY-v1", canonical));
        for (var entry : entries) {
            jdbc.sql("""
                    insert into iam.aces (acl_id, principal_id, action, effect, valid_from, expires_at, created_by,
                        emergency_grant_id)
                    values (:acl, :principal, :action, :effect, :from, :until, :actor, :grant) on conflict do nothing
                    """).param("acl", id).param("principal", entry.principalId()).param("action", entry.action())
                    .param("effect", entry.effect()).param("from", entry.validFrom()).param("until", entry.expiresAt())
                    .param("actor", actor).param("grant", entry.grant()).update();
        }
        return id;
    }

    @Override
    public List<EmergencyAccessEntry> entries(UUID acl) {
        return jdbc.sql("""
                select principal_id, action, effect, valid_from, expires_at, emergency_grant_id from iam.aces
                 where acl_id = :acl
                 order by principal_id, action, effect, valid_from, expires_at nulls last, emergency_grant_id nulls first
                """).param("acl", acl).query((rs, i) -> new EmergencyAccessEntry(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getString(3), rs.getObject(4, OffsetDateTime.class),
                        rs.getObject(5, OffsetDateTime.class), rs.getObject(6, UUID.class))).list();
    }
}
