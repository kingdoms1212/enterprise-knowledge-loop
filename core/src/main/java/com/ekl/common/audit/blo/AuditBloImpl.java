// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S106] 2027-01-01 시험에서만 쓰던 읽기 메서드 지움
package com.ekl.common.audit.blo;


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
}
