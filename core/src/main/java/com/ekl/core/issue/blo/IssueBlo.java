package com.ekl.core.issue.blo;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;

public interface IssueBlo {
    Optional<IssueSummary> findReadable(UUID resourceId, ResourceReadScope scope);
}
