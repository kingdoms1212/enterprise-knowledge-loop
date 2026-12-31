// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S108] 2027-01-01 Service의 TransactionTemplate 흐름을 flow로: 발송이 통째로 실패하면 되돌린 뒤 따로 기록
package com.ekl.core.distribution.flow;

import com.ekl.core.distribution.DistributionFailures;
import com.ekl.core.distribution.service.DistributionDeliveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class DistributionDeliveryFlowImpl implements DistributionDeliveryFlow {
    private static final Logger log = LoggerFactory.getLogger(DistributionDeliveryFlowImpl.class);
    private final DistributionDeliveryService delivery;

    DistributionDeliveryFlowImpl(DistributionDeliveryService delivery) {
        this.delivery = delivery;
    }

    @Override
    public boolean deliverNext() {
        var work = delivery.next().orElse(null);
        if (work == null) {
            return false;
        }
        try {
            return delivery.deliver(work);
        } catch (RuntimeException failure) {
            var code = DistributionFailures.code(failure);
            log.warn("distribution delivery failed distribution={} code={}", work.distributionId(), code, failure);
            delivery.fail(work, code);
            return true;
        }
    }
}
