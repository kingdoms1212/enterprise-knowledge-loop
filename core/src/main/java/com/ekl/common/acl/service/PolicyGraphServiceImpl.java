// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S060] 2026-12-09 DAO 대신 PolicyGraphBlo 사용 (계층 규칙)
package com.ekl.common.acl.service;

import java.util.Collection;
import java.util.UUID;

import com.ekl.common.acl.blo.PolicyGraphBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyGraphServiceImpl implements PolicyGraphService {
    private final PolicyGraphBlo graph;

    PolicyGraphServiceImpl(PolicyGraphBlo graph) {
        this.graph = graph;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void dependenciesChanged(Collection<UUID> resourceIds) {
        graph.refreshDependencies(resourceIds);
    }
}
