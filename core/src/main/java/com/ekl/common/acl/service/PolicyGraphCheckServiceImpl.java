// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S052] 2026-12-09 원장과 검색 조회 표의 정합성 점검
// [S060] 2026-12-09 점검 로직을 PolicyGraphBlo로 옮김 (계층 규칙)
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.common.acl.service;

import com.ekl.common.acl.blo.PolicyGraphBlo;
import org.springframework.stereotype.Service;

@Service
class PolicyGraphCheckServiceImpl implements PolicyGraphCheckService {
    private final PolicyGraphBlo graph;

    PolicyGraphCheckServiceImpl(PolicyGraphBlo graph) {
        this.graph = graph;
    }

    @Override
    public Result checkAndRepair() {
        var drift = graph.checkAndRepair();
        return new Result(drift.paths(), drift.dependencies());
    }
}
