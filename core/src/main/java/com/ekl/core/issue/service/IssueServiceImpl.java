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
