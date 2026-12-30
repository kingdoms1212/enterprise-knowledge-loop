// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S090] 2026-12-30 받는 사람마다의 저장점(NESTED)을 Service로: BLO는 트랜잭션을 열지 않음
package com.ekl.core.distribution.service;

import com.ekl.core.distribution.DistributionWork;
import com.ekl.core.distribution.blo.DistributionDeliveryBlo;
import com.ekl.core.distribution.dao.DistributionDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class DistributionDeliveryServiceImpl implements DistributionDeliveryService {
    private final DistributionDeliveryBlo delivery;
    private final TransactionTemplate transaction;
    private final TransactionTemplate savepoint;

    DistributionDeliveryServiceImpl(DistributionDeliveryBlo delivery, PlatformTransactionManager transactions) {
        this.delivery = delivery;
        this.transaction = new TransactionTemplate(transactions);
        this.savepoint = new TransactionTemplate(transactions);
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    @Override
    public boolean deliverNext() {
        var work = transaction.execute(status -> delivery.next().orElse(null));
        if (work == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(transaction.execute(status -> deliver(work)));
        } catch (RuntimeException failure) {
            var code = failure instanceof ResponseStatusException status
                    ? "HTTP_" + status.getStatusCode().value() : failure.getClass().getSimpleName();
            transaction.executeWithoutResult(status -> delivery.fail(work, code));
            return true;
        }
    }

    /** Every current reader; a failure for one recipient is rolled back to its savepoint and recorded as FAILED. */
    private boolean deliver(DistributionWork work) {
        var recipients = delivery.start(work).orElse(null);
        if (recipients == null) {
            return false;
        }
        for (var recipient : recipients) {
            if (!delivery.readable(work, recipient)) {
                continue;
            }
            try {
                savepoint.executeWithoutResult(status -> delivery.deliverTo(work, recipient));
            } catch (RuntimeException failure) {
                delivery.failRecipient(work, recipient, failure.getClass().getSimpleName());
            }
        }
        delivery.finish(work);
        return true;
    }
}
