// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 감사 기록은 감사 DAO 하나가 씀(업무 DAO마다 있던 insert를 모음)
package com.ekl.common.audit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

/**
 * One audit event as {@code audit.audit_events} stores it. {@link #after(Object...)} builds {@code after_meta}
 * in SQL ({@code jsonb_build_object}) with the value types kept (text, uuid, timestamptz, number, boolean), as the
 * business DAOs wrote it before; {@link #beforeJson}/{@link #afterJson} take JSON text as it is.
 */
public record AuditEvent(UUID organizationId, UUID actorId, UUID actorAssignmentId, Long contextRevision,
                         String action, String targetType, UUID targetId, String decision, String reasonCode,
                         UUID requestId, String beforeJson, String afterJson, Map<String, Object> after) {
    public AuditEvent {
        after = after == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(after));
        if (afterJson != null && after != null) throw new IllegalArgumentException("after_meta twice");
    }

    /** An allowed action by {@code actor} on {@code target}. */
    public static AuditEvent allow(UUID organization, UUID actor, String action, String targetType, UUID target) {
        return new AuditEvent(organization, actor, null, null, action, targetType, target, "ALLOW", null, null,
                null, null, null);
    }

    /** The session's organization and account, with its assignment and context revision. */
    public static AuditEvent allow(SessionContext session, String action, String targetType, UUID target) {
        return allow(session.organizationId(), session.accountId(), action, targetType, target)
                .assignment(session.assignmentId(), session.contextRevision());
    }

    public AuditEvent assignment(UUID assignment, Long revision) {
        return new AuditEvent(organizationId, actorId, assignment, revision, action, targetType, targetId, decision,
                reasonCode, requestId, beforeJson, afterJson, after);
    }

    public AuditEvent reason(String code) {
        return new AuditEvent(organizationId, actorId, actorAssignmentId, contextRevision, action, targetType,
                targetId, decision, code, requestId, beforeJson, afterJson, after);
    }

    public AuditEvent request(UUID request) {
        return new AuditEvent(organizationId, actorId, actorAssignmentId, contextRevision, action, targetType,
                targetId, decision, reasonCode, request, beforeJson, afterJson, after);
    }

    public AuditEvent beforeJson(String json) {
        return new AuditEvent(organizationId, actorId, actorAssignmentId, contextRevision, action, targetType,
                targetId, decision, reasonCode, requestId, json, afterJson, after);
    }

    public AuditEvent afterJson(String json) {
        return new AuditEvent(organizationId, actorId, actorAssignmentId, contextRevision, action, targetType,
                targetId, decision, reasonCode, requestId, beforeJson, json, after);
    }

    /** {@code after_meta} from name and value pairs; a null value stays a JSON null. */
    public AuditEvent after(Object... pairs) {
        if (pairs.length % 2 != 0) throw new IllegalArgumentException("name and value pairs");
        var values = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) values.put((String) pairs[i], pairs[i + 1]);
        return new AuditEvent(organizationId, actorId, actorAssignmentId, contextRevision, action, targetType,
                targetId, decision, reasonCode, requestId, beforeJson, afterJson, values);
    }
}
