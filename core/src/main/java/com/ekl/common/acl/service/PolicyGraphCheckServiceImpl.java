// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S052] 2026-12-09 원장과 검색 조회 표의 정합성 점검
package com.ekl.common.acl.service;

import com.ekl.common.acl.dao.PolicyGraphDao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyGraphCheckServiceImpl implements PolicyGraphCheckService {
    private static final Logger log = LoggerFactory.getLogger(PolicyGraphCheckServiceImpl.class);
    private static final int BATCH = 1000;
    private final PolicyGraphDao graph;

    PolicyGraphCheckServiceImpl(PolicyGraphDao graph) {
        this.graph = graph;
    }

    /**
     * A drift means a change path forgot to refresh the tables, so it is logged as an error. Repair recomputes the
     * rows from the ledger, the same statement the change path runs, so running it twice is harmless.
     */
    @Override
    @Transactional
    public Result checkAndRepair() {
        var paths = graph.driftedPaths(BATCH);
        var dependencies = graph.driftedDependencies(BATCH);
        if (!paths.isEmpty()) graph.refreshPaths(paths);
        if (!dependencies.isEmpty()) graph.refreshDependencies(dependencies);
        if (!paths.isEmpty() || !dependencies.isEmpty()) {
            log.error("search lookup tables drifted from the ledger and were rewritten paths={} dependencies={} sample={}",
                    paths.size(), dependencies.size(), paths.isEmpty() ? dependencies.getFirst() : paths.getFirst());
        }
        return new Result(paths.size(), dependencies.size());
    }
}
