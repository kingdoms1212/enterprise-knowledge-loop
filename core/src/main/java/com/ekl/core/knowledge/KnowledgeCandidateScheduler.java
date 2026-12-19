// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
package com.ekl.core.knowledge;

import com.ekl.core.knowledge.service.KnowledgeFollowUpService;
import com.ekl.framework.batch.BatchJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodic knowledge candidate detection (design 4.4.1: found by a job, never computed on screen open). */
@Component
class KnowledgeCandidateScheduler implements BatchJob {
    private final KnowledgeFollowUpService followUps;

    KnowledgeCandidateScheduler(KnowledgeFollowUpService followUps) {
        this.followUps = followUps;
    }

    @Override
    public String name() {
        return "knowledge-candidates";
    }

    @Override
    public int run() {
        return followUps.detect();
    }

    /** Core's own trigger; off when Airflow schedules batch jobs (ekl.batch.scheduler=airflow). */
    @Component
    @EnableScheduling
    @ConditionalOnExpression("${ekl.knowledge-candidates.enabled:true} and '${ekl.batch.scheduler:core}' == 'core'")
    static class Trigger {
        private final KnowledgeCandidateScheduler job;

        Trigger(KnowledgeCandidateScheduler job) {
            this.job = job;
        }

        @Scheduled(initialDelayString = "${ekl.knowledge-candidates.initial-delay-ms:60000}",
                fixedDelayString = "${ekl.knowledge-candidates.poll-ms:3600000}")
        void detect() {
            job.run();
        }
    }
}
