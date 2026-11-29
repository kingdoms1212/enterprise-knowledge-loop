package com.ekl.core.issue.dao;

import java.util.Optional;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;

public interface IssueDao {
    Optional<IssueSummary> findReadable(ResourceReadScope scope);
}
