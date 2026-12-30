// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.dao;

import java.util.Collection;

/**
 * Owns the resource dependency ledger (iam.resource_dependencies) and keeps the search lookup tables iam.resource_policy_paths and iam.resource_dependency_closure in step with the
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

    /** {@code resource} needs READ on {@code dependsOn} (a knowledge version and its source). */
    void addDependency(java.util.UUID resource, java.util.UUID dependsOn);

    /** A new revision depends on what the revision it was made from depends on. */
    void copyDependencies(java.util.UUID from, java.util.UUID to);

    /** Drops the version's dependency on the document when none of its sources is from that document any more. */
    void dropUnusedDocumentDependency(java.util.UUID version, java.util.UUID document);
}
