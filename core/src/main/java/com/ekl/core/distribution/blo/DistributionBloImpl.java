// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 객체별 기본 조회(BaseBlo): 권한 판정 → 행 조회 → 열람 감사, 목록은 권한 조건 + 검색 + 쪽
package com.ekl.core.distribution.blo;

import org.springframework.stereotype.Component;

import com.ekl.framework.blo.BaseBloImpl;
import com.ekl.framework.blo.ReadAudit;
import com.ekl.framework.blo.ResourcePermissions;
import com.ekl.core.distribution.DistributionSummary;
import com.ekl.core.distribution.dao.DistributionDao;

@Component
class DistributionBloImpl extends BaseBloImpl<DistributionSummary> implements DistributionBlo {
    DistributionBloImpl(DistributionDao dao, ResourcePermissions permissions, ReadAudit audit) {
        super(dao, permissions, audit);
    }

    @Override
    protected String resourceType() {
        return "KNOWLEDGE_VERSION";
    }
}
