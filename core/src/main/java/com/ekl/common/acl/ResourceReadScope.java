// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.acl;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** A resource and policy revision already allowed for READ by the Core permission layer. */
public record ResourceReadScope(UUID organizationId, UUID resourceId, UUID aclId, long policyRevision) {
    public ResourceReadScope {
        Objects.requireNonNull(organizationId);
        Objects.requireNonNull(resourceId);
        Objects.requireNonNull(aclId);
        if (policyRevision < 1) {
            throw new IllegalArgumentException("policyRevision must be positive");
        }
    }

    public Map<String, ?> sqlParameters() {
        return Map.of("organizationId", organizationId, "resourceId", resourceId,
                "aclId", aclId, "policyRevision", policyRevision);
    }
}
