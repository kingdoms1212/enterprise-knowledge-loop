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
