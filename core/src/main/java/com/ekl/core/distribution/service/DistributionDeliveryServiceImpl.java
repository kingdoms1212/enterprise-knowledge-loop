// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S090] 2026-12-30 받는 사람마다의 저장점(NESTED)을 Service로: BLO는 트랜잭션을 열지 않음
// [S096] 2026-12-31 실패 기록은 고정 코드만(작업 운영 화면 응답에 Java 예외 이름이 나가지 않게), 예외 이름은 서버 로그에만
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S108] 2027-01-01 TransactionTemplate 대신 선언적 트랜잭션, 받는 사람마다의 저장점은 지금 트랜잭션의 savepoint로
package com.ekl.core.distribution.service;

import java.util.Optional;

import com.ekl.core.distribution.DistributionFailures;
import com.ekl.core.distribution.DistributionWork;
import com.ekl.core.distribution.blo.DistributionDeliveryBlo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

@Service
class DistributionDeliveryServiceImpl implements DistributionDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(DistributionDeliveryServiceImpl.class);
    private final DistributionDeliveryBlo delivery;

    DistributionDeliveryServiceImpl(DistributionDeliveryBlo delivery) {
        this.delivery = delivery;
    }

    @Override
    @Transactional
    public Optional<DistributionWork> next() {
        return delivery.next();
    }

    /**
     * One recipient's failure must not undo the others, so each delivery gets a savepoint of this transaction
     * (Spring's SavepointManager on the current TransactionStatus; the same as a NESTED call, without a second bean).
     */
    @Override
    @Transactional
    public boolean deliver(DistributionWork work) {
        var recipients = delivery.start(work).orElse(null);
        if (recipients == null) {
            return false;
        }
        var status = TransactionAspectSupport.currentTransactionStatus();
        for (var recipient : recipients) {
            if (!delivery.readable(work, recipient)) {
                continue;
            }
            var savepoint = status.createSavepoint();
            try {
                delivery.deliverTo(work, recipient);
                status.releaseSavepoint(savepoint);
            } catch (RuntimeException failure) {
                status.rollbackToSavepoint(savepoint);
                var code = DistributionFailures.code(failure);
                log.warn("distribution recipient failed distribution={} code={}", work.distributionId(), code, failure);
                delivery.failRecipient(work, recipient, code);
            }
        }
        delivery.finish(work);
        return true;
    }

    @Override
    @Transactional
    public void fail(DistributionWork work, String code) {
        delivery.fail(work, code);
    }
}
