// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.blo.IssueBlo;
import com.ekl.framework.service.BaseService;
import org.springframework.stereotype.Service;

@Service
class IssueServiceImpl extends BaseService<IssueSummary, ResourceReadScope> implements IssueService {
    private final IssueBlo blo;

    IssueServiceImpl(IssueBlo blo) {
        this.blo = blo;
    }

    @Override
    protected Optional<IssueSummary> read(UUID resourceId, ResourceReadScope scope) {
        return blo.findReadable(resourceId, scope);
    }
}
