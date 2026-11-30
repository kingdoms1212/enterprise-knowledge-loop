// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.core.distribution.blo;

import java.util.Optional;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.distribution.DistributionSummary;
import com.ekl.core.distribution.dao.DistributionDao;
import com.ekl.framework.blo.BaseBlo;
import org.springframework.stereotype.Component;

@Component
class DistributionBloImpl extends BaseBlo<DistributionSummary, ResourceReadScope> implements DistributionBlo {
    private final DistributionDao dao;

    DistributionBloImpl(DistributionDao dao) {
        super(ResourceReadScope::resourceId);
        this.dao = dao;
    }

    @Override
    protected Optional<DistributionSummary> load(ResourceReadScope scope) {
        return dao.findReadable(scope);
    }
}
