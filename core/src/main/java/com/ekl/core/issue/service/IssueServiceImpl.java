// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S101] 2027-01-01 상속 없이 조합으로: BaseBlo·BaseService 대신 DAO·BLO 인터페이스를 주입받아 기본 조회를 직접 부름
package com.ekl.core.issue.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.blo.IssueBlo;
import com.ekl.framework.dao.ReadScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueServiceImpl implements IssueService {
    private final IssueBlo blo;

    IssueServiceImpl(IssueBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IssueSummary> findReadable(UUID id, ReadScope scope) {
        return blo.findReadable(id, scope);
    }
}
