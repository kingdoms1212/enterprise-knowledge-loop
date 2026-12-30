// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조의 ReadScope: BaseDao.findReadable이 붙이는 정책 조건
package com.ekl.common.acl;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** A resource and policy revision already allowed for READ by the Core permission layer. */
public record ResourceReadScope(UUID organizationId, UUID resourceId, UUID aclId, long policyRevision)
        implements com.ekl.framework.dao.ReadScope {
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

    /**
     * The resource under the same policy: same organization, ACL and revision, not blocked, classified. A policy
     * change in between makes the read empty instead of returning a row the decision no longer covers.
     */
    @Override
    public com.ekl.framework.dao.Condition condition(String resourceExpression) {
        return new com.ekl.framework.dao.Condition("""
                exists (select 1 from iam.resource_policies __sp where __sp.resource_id = %s
                         and __sp.resource_id = :__sp_resource and __sp.organization_id = :__sp_org
                         and __sp.acl_id = :__sp_acl and __sp.policy_revision = :__sp_revision
                         and not __sp.blocked and __sp.classification_level is not null)""".formatted(resourceExpression),
                Map.of("__sp_resource", resourceId, "__sp_org", organizationId, "__sp_acl", aclId,
                        "__sp_revision", policyRevision));
    }
}
