// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
// [S070] 2026-12-26 서버 여러 대 중 한 대만 실행(BatchRunner 이름 잠금)
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.common.acl;

import com.ekl.common.acl.service.NoReaderService;
import com.ekl.framework.batch.BatchJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily check for resources nobody can read after leaves and transfers (design 3.15.2), one transaction per organization. */
@Component
class NoReaderScheduler implements BatchJob {
    static final String NAME = "no-reader-check";
    private final NoReaderService service;

    NoReaderScheduler(NoReaderService service) {
        this.service = service;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public int run() {
        int found = 0;
        for (var organization : service.organizations()) {
            found += service.daily(organization);
        }
        return found;
    }

    /** Core's own trigger; off when Airflow schedules batch jobs (ekl.batch.scheduler=airflow). */
    @Component
    @EnableScheduling
    @ConditionalOnExpression("${ekl.no-reader.enabled:true} and '${ekl.batch.scheduler:core}' == 'core'")
    static class Trigger {
        private final com.ekl.framework.batch.BatchRunner runner;

        Trigger(com.ekl.framework.batch.BatchRunner runner) {
            this.runner = runner;
        }

        @Scheduled(cron = "${ekl.no-reader.cron:0 30 3 * * *}")
        void daily() {
            runner.runOnce(NAME);
        }
    }
}
