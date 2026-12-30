// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.audit.service;

import java.util.Optional;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.ekl.common.audit.AuditEventSummary;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.blo.AuditBlo;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
class AuditServiceImpl implements AuditService {
    private final AuditBlo blo;

    AuditServiceImpl(AuditBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public void recordAccess(ResourceAccessAudit access) {
        blo.recordAccess(access);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AuditEventSummary> findEvent(UUID organizationId, UUID eventId, OffsetDateTime occurredAt) {
        return blo.findEvent(organizationId, eventId, occurredAt);
    }
}
