// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S052] 2026-12-09 원장과 검색 조회 표의 정합성 점검
package com.ekl.common.acl;

import com.ekl.common.acl.service.PolicyGraphCheckService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily comparison of the search lookup tables with the ledger (design 6.5.2). */
@Component
@ConditionalOnProperty(name = "ekl.policy-graph-check.enabled", havingValue = "true", matchIfMissing = true)
class PolicyGraphCheckScheduler {
    private final PolicyGraphCheckService service;

    PolicyGraphCheckScheduler(PolicyGraphCheckService service) {
        this.service = service;
    }

    @Scheduled(cron = "${ekl.policy-graph-check.cron:0 50 3 * * *}")
    void daily() {
        service.checkAndRepair();
    }
}
