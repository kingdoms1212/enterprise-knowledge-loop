package com.ekl.core.voice;

import com.ekl.core.voice.service.VoiceIntakeJobService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.voice.worker-enabled", matchIfMissing = true)
class VoiceIntakeScheduler {
    private final VoiceIntakeJobService jobs;

    VoiceIntakeScheduler(VoiceIntakeJobService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${ekl.voice.poll-ms:1000}")
    public void poll() {
        jobs.processNext();
    }
}
