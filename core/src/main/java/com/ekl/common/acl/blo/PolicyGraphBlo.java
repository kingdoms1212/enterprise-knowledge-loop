// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 서비스가 DAO를 직접 부르던 곳을 BLO로 옮김 (계층 규칙)
package com.ekl.common.acl.blo;

import java.util.Collection;
import java.util.UUID;

/** Search lookup tables (resource_policy_paths, resource_dependency_closure) derived from the policy ledger. */
public interface PolicyGraphBlo {
    /** Rows rewritten because they differed from the ledger. */
    record Drift(int paths, int dependencies) {}

    void refreshDependencies(Collection<UUID> resourceIds);

    Drift checkAndRepair();
}
