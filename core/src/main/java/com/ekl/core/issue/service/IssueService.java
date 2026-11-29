package com.ekl.core.issue.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;

public interface IssueService {
    Optional<IssueSummary> findReadable(UUID resourceId, ResourceReadScope scope);
}
