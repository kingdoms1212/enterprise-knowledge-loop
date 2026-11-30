// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.blo;

import java.util.Optional;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.dao.IssueDao;
import com.ekl.framework.blo.BaseBlo;
import org.springframework.stereotype.Component;

@Component
class IssueBloImpl extends BaseBlo<IssueSummary, ResourceReadScope> implements IssueBlo {
    private final IssueDao dao;

    IssueBloImpl(IssueDao dao) {
        super(ResourceReadScope::resourceId);
        this.dao = dao;
    }

    @Override
    protected Optional<IssueSummary> load(ResourceReadScope scope) {
        return dao.findReadable(scope);
    }
}
