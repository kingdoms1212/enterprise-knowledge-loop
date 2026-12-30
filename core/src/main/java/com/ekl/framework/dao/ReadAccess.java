// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 목록 조회의 조직·권한 조건
package com.ekl.framework.dao;

import java.util.Objects;
import java.util.UUID;

/**
 * Who reads a list. For secured tables it carries the permission condition (the ACL id sets the permission layer
 * computed for the person, ADR15); BaseDao appends it last to every list query. Open tables only use the
 * organization.
 */
public interface ReadAccess {
    UUID organizationId();

    /** The READ condition on the resource {@code resourceExpression} and its policy, or null for organization only. */
    Condition condition(String resourceExpression);

    /**
     * No organization: for system tables without an organization column (idempotency keys, the job queue), whose
     * rows the caller narrows by key. A table with an organization column refuses it.
     */
    static ReadAccess byKey() {
        return new ReadAccess() {
            @Override
            public UUID organizationId() {
                return null;
            }

            @Override
            public Condition condition(String resourceExpression) {
                return null;
            }
        };
    }

    /** Organization only: allowed for open and append-only tables, refused by secured ones. */
    static ReadAccess organization(UUID organizationId) {
        Objects.requireNonNull(organizationId);
        return new ReadAccess() {
            @Override
            public UUID organizationId() {
                return organizationId;
            }

            @Override
            public Condition condition(String resourceExpression) {
                return null;
            }
        };
    }
}
