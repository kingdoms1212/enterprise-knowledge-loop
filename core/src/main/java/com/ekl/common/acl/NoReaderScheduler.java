package com.ekl.common.acl;

import com.ekl.common.acl.service.NoReaderService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily check for resources nobody can read after leaves and transfers (design 3.15.2), one transaction per organization. */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.no-reader.enabled", havingValue = "true", matchIfMissing = true)
class NoReaderScheduler {
    private final NoReaderService service;

    NoReaderScheduler(NoReaderService service) {
        this.service = service;
    }

    @Scheduled(cron = "${ekl.no-reader.cron:0 30 3 * * *}")
    void daily() {
        for (var organization : service.organizations()) {
            service.daily(organization);
        }
    }
}
