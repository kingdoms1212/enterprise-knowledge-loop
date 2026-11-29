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
