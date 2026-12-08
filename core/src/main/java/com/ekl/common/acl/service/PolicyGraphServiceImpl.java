// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.service;

import java.util.Collection;
import java.util.UUID;

import com.ekl.common.acl.dao.PolicyGraphDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyGraphServiceImpl implements PolicyGraphService {
    private final PolicyGraphDao dao;

    PolicyGraphServiceImpl(PolicyGraphDao dao) {
        this.dao = dao;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void dependenciesChanged(Collection<UUID> resourceIds) {
        dao.refreshDependencies(resourceIds);
    }
}
