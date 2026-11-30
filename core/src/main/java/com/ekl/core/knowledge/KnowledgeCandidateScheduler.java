// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
package com.ekl.core.knowledge;

import com.ekl.core.knowledge.service.KnowledgeFollowUpService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodic knowledge candidate detection (design 4.4.1: found by a job, never computed on screen open). */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.knowledge-candidates.enabled", havingValue = "true", matchIfMissing = true)
class KnowledgeCandidateScheduler {
    private final KnowledgeFollowUpService followUps;

    KnowledgeCandidateScheduler(KnowledgeFollowUpService followUps) {
        this.followUps = followUps;
    }

    @Scheduled(initialDelayString = "${ekl.knowledge-candidates.initial-delay-ms:60000}",
            fixedDelayString = "${ekl.knowledge-candidates.poll-ms:3600000}")
    void detect() {
        followUps.detect();
    }
}
