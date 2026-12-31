// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 조회 템플릿의 열람 감사(구현은 common/audit의 AuditBlo)
package com.ekl.framework.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;

/** Records one read of a secured resource, allowed or refused (implemented by common/audit AuditBlo). */
public interface ReadAudit {
    void recordRead(SessionContext session, UUID resourceId, String resourceType, ReadDecision decision, boolean found);
}
