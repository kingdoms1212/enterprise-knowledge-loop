// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S091] 2026-12-30 표 소유: 감사 표(audit.audit_events)의 유일한 쓰기 DAO
package com.ekl.common.audit.dao;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.AuditEventSummary;
import com.ekl.common.audit.ResourceAccessAudit;

/** The owner of {@code audit.audit_events}: every audit row is added here, none is changed. */
public interface AuditDao {
    void recordAccess(ResourceAccessAudit access);

    void record(AuditEvent event);

    Optional<AuditEventSummary> findEvent(UUID organizationId, UUID eventId, OffsetDateTime occurredAt);
}
