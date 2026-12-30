// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 서비스가 DAO를 직접 부르던 곳을 BLO로 옮김 (계층 규칙)
package com.ekl.common.acl.blo;

import com.ekl.common.acl.PolicyGraphDrift;
import java.util.Collection;
import java.util.UUID;

import com.ekl.common.acl.dao.PolicyGraphDao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class PolicyGraphBloImpl implements PolicyGraphBlo {
    private static final Logger log = LoggerFactory.getLogger(PolicyGraphBloImpl.class);
    private static final int BATCH = 1000;
    private final PolicyGraphDao graph;

    PolicyGraphBloImpl(PolicyGraphDao graph) {
        this.graph = graph;
    }

    @Override
    public void refreshDependencies(Collection<UUID> resourceIds) {
        graph.refreshDependencies(resourceIds);
    }

    /**
     * A drift means a change path forgot to refresh the tables, so it is logged as an error. Repair recomputes the
     * rows from the ledger, the same statement the change path runs, so running it twice is harmless.
     */
    @Override
    public PolicyGraphDrift checkAndRepair() {
        var paths = graph.driftedPaths(BATCH);
        var dependencies = graph.driftedDependencies(BATCH);
        if (!paths.isEmpty()) graph.refreshPaths(paths);
        if (!dependencies.isEmpty()) graph.refreshDependencies(dependencies);
        if (!paths.isEmpty() || !dependencies.isEmpty()) {
            log.error("search lookup tables drifted from the ledger and were rewritten paths={} dependencies={} sample={}",
                    paths.size(), dependencies.size(), paths.isEmpty() ? dependencies.getFirst() : paths.getFirst());
        }
        return new PolicyGraphDrift(paths.size(), dependencies.size());
    }
}
