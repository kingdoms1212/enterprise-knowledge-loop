// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.dao;

import java.util.Collection;

/**
 * Keeps the search lookup tables iam.resource_policy_paths and iam.resource_dependency_closure in step with the
 * policy parent links and the resource dependencies. Callers run it in the transaction that changed them.
 */
public interface PolicyGraphDao {
    /** Rewrites the ancestor rows of the given resources and of every resource below them. */
    void refreshPaths(Collection<java.util.UUID> resourceIds);

    /** Rewrites the source rows of the given resources and of every resource that depends on them. */
    void refreshDependencies(Collection<java.util.UUID> resourceIds);

    /** Resources whose ancestor rows differ from what the ledger gives now (at most limit). */
    java.util.List<java.util.UUID> driftedPaths(int limit);

    /** Resources whose source rows differ from what the ledger gives now (at most limit). */
    java.util.List<java.util.UUID> driftedDependencies(int limit);
}
