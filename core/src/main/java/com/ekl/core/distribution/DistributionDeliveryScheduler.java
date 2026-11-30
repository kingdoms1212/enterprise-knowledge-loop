// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.distribution;

import com.ekl.core.distribution.service.DistributionDeliveryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.distribution.enabled", havingValue = "true", matchIfMissing = true)
class DistributionDeliveryScheduler {
    private final DistributionDeliveryService delivery;

    DistributionDeliveryScheduler(DistributionDeliveryService delivery) {
        this.delivery = delivery;
    }

    @Scheduled(fixedDelayString = "${ekl.distribution.poll-ms:2000}")
    void deliver() {
        delivery.deliverNext();
    }
}
