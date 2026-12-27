// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S052] 2026-12-09 원장과 검색 조회 표의 정합성 점검
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
// [S070] 2026-12-26 서버 여러 대 중 한 대만 실행(BatchRunner 이름 잠금)
package com.ekl.common.acl;

import com.ekl.common.acl.service.PolicyGraphCheckService;
import com.ekl.framework.batch.BatchJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily comparison of the search lookup tables with the ledger (design 6.5.2). */
@Component
class PolicyGraphCheckScheduler implements BatchJob {
    private final PolicyGraphCheckService service;

    PolicyGraphCheckScheduler(PolicyGraphCheckService service) {
        this.service = service;
    }

    @Override
    public String name() {
        return "policy-graph-check";
    }

    @Override
    public int run() {
        var result = service.checkAndRepair();
        return result.paths() + result.dependencies();
    }

    /** Core's own trigger; off when Airflow schedules batch jobs (ekl.batch.scheduler=airflow). */
    @Component
    @ConditionalOnExpression("${ekl.policy-graph-check.enabled:true} and '${ekl.batch.scheduler:core}' == 'core'")
    static class Trigger {
        private final PolicyGraphCheckScheduler job;
        private final com.ekl.framework.batch.BatchRunner runner;

        Trigger(PolicyGraphCheckScheduler job, com.ekl.framework.batch.BatchRunner runner) {
            this.job = job;
            this.runner = runner;
        }

        @Scheduled(cron = "${ekl.policy-graph-check.cron:0 50 3 * * *}")
        void daily() {
            runner.runOnce(job);
        }
    }
}
