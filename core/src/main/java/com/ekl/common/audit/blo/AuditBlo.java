// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S106] 2027-01-01 시험에서만 쓰던 읽기 메서드 지움
// [S107] 2027-01-01 framework ReadAudit 구현(기본 조회 템플릿의 열람 감사)
package com.ekl.common.audit.blo;


import com.ekl.common.audit.ResourceAccessAudit;

public interface AuditBlo extends com.ekl.framework.blo.ReadAudit {
    void recordAccess(ResourceAccessAudit access);

    /** A read through the base template: READ, or EMERGENCY_READ when an emergency grant allowed it. */
    @Override
    default void recordRead(com.ekl.framework.session.SessionContext session, java.util.UUID resourceId,
                            String resourceType, com.ekl.framework.blo.ReadDecision decision, boolean found) {
        var reason = decision.allowed() && !found ? "RESOURCE_NOT_FOUND" : decision.reasonCode();
        recordAccess(new ResourceAccessAudit(session, decision.personId(), resourceId, resourceType,
                found && decision.emergency() ? "EMERGENCY_READ" : "READ", found, reason, decision.policyRevision()));
    }
}
