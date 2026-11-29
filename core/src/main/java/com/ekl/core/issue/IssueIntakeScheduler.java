package com.ekl.core.issue;

import com.ekl.core.issue.service.IssueIntakeJobService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.voice.worker-enabled", matchIfMissing = true)
class IssueIntakeScheduler {
    private final IssueIntakeJobService jobs;

    IssueIntakeScheduler(IssueIntakeJobService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${ekl.voice.poll-ms:1000}")
    public void poll() {
        jobs.processNext();
    }
}
