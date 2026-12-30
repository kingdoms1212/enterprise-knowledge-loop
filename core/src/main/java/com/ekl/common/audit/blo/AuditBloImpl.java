// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.audit.blo;

import java.util.Optional;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.ekl.common.audit.AuditEventSummary;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.dao.AuditDao;
import org.springframework.stereotype.Component;

@Component
class AuditBloImpl implements AuditBlo {
    private final AuditDao dao;

    AuditBloImpl(AuditDao dao) {
        this.dao = dao;
    }

    @Override
    public void recordAccess(ResourceAccessAudit access) {
        dao.recordAccess(access);
    }

    @Override
    public Optional<AuditEventSummary> findEvent(UUID organizationId, UUID eventId, OffsetDateTime occurredAt) {
        if (!(organizationId != null && eventId != null && occurredAt != null)) {
            return Optional.empty();
        }
        return dao.findEvent(organizationId, eventId, occurredAt);
    }
}
