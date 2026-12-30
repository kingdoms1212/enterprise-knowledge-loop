// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조: 감사 표는 AppendOnlyDao(insert·조회만)
// [S091] 2026-12-30 표 소유: 업무 DAO마다 있던 감사 insert를 record 하나로, 접근 기록·조회는 Base 메서드로
package com.ekl.common.audit.dao;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.AuditEventSummary;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.framework.dao.AppendOnlyDao;
import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.QueryPage;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.SearchCondition;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AuditDaoImpl extends AppendOnlyDao<AuditEventSummary> implements AuditDao {
    AuditDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("audit.audit_events", AuditEventSummary.class).appendOnly());
    }

    @Override
    public void recordAccess(ResourceAccessAudit access) {
        var session = access.session();
        insert(Values.of("organization_id", session.organizationId()).and("actor_id", session.accountId())
                .and("actor_person_id", access.personId()).and("actor_employment_id", session.employmentId())
                .and("actor_assignment_id", session.assignmentId())
                .and("context_revision", session.contextRevision()).and("action", access.action())
                .and("target_type", access.resourceType()).and("target_resource_id", access.resourceId())
                .and("decision", access.allowed() ? "ALLOW" : "DENY").and("reason_code", access.reasonCode())
                .and("policy_revision", access.policyRevision()));
    }

    /**
     * {@code after_meta} is built in SQL so each value keeps its database type in the JSON (a timestamptz stays in
     * the database's format), as the business DAOs wrote it before the audit insert moved here.
     */
    @Override
    public void record(AuditEvent event) {
        var parameters = new HashMap<String, Object>();
        parameters.put("org", event.organizationId());
        parameters.put("actor", event.actorId());
        parameters.put("assignment", event.actorAssignmentId());
        parameters.put("revision", event.contextRevision());
        parameters.put("action", event.action());
        parameters.put("type", event.targetType());
        parameters.put("target", event.targetId());
        parameters.put("decision", event.decision());
        parameters.put("reason", event.reasonCode());
        parameters.put("request", event.requestId());
        parameters.put("before", event.beforeJson());
        String after;
        if (event.after() != null) {
            var pairs = new ArrayList<String>();
            int index = 0;
            for (Map.Entry<String, Object> entry : event.after().entrySet()) {
                var name = "m" + index++;
                pairs.add("'" + key(entry.getKey()) + "', cast(:" + name + " as " + type(entry.getValue()) + ")");
                parameters.put(name, entry.getValue() instanceof UUID uuid ? uuid.toString() : entry.getValue());
            }
            after = "jsonb_build_object(" + String.join(", ", pairs) + ")";
        } else {
            after = "cast(:after as jsonb)";
            parameters.put("after", event.afterJson());
        }
        // [고유 SQL] 감사 메타(after_meta)를 값마다 형식을 정해 jsonb_build_object로 만듦
        jdbc().sql("""
                insert into audit.audit_events (organization_id, actor_id, actor_assignment_id, context_revision,
                    action, target_type, target_resource_id, decision, reason_code, request_id, before_meta, after_meta)
                values (:org, :actor, :assignment, :revision, :action, :type, :target, :decision, :reason, :request,
                    cast(:before as jsonb), """ + after + ")").params(parameters).update();
    }

    @Override
    public Optional<AuditEventSummary> findEvent(UUID organizationId, UUID eventId, OffsetDateTime occurredAt) {
        return findBySearch(ReadAccess.organization(organizationId), Query.<AuditEventSummary>all()
                .where(SearchCondition.equalTo("id", eventId))
                .where(SearchCondition.equalTo("occurred_at", occurredAt)).page(QueryPage.first(1)))
                .stream().findFirst();
    }

    private static String key(String name) {
        if (!name.matches("[a-z_]+")) throw new IllegalArgumentException("audit meta key " + name);
        return name;
    }

    private static String type(Object value) {
        if (value == null || value instanceof String || value instanceof UUID) return "text";
        if (value instanceof OffsetDateTime) return "timestamptz";
        if (value instanceof Boolean) return "boolean";
        if (value instanceof Integer || value instanceof Long) return "bigint";
        throw new IllegalArgumentException("audit meta value " + value.getClass().getSimpleName());
    }
}
