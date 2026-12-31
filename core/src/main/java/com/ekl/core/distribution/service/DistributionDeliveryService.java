// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S108] 2027-01-01 단계(받기·발송·실패 기록)마다 Service 트랜잭션, 순서는 DistributionDeliveryFlow
package com.ekl.core.distribution.service;

import java.util.Optional;

import com.ekl.core.distribution.DistributionWork;

/** The steps of one distribution run, each its own transaction; the order is DistributionDeliveryFlow's. */
public interface DistributionDeliveryService {
    /** Claims the oldest ready distribution. */
    Optional<DistributionWork> next();

    /**
     * Delivers to every current reader in one transaction; a failure for one recipient is rolled back to its savepoint
     * and recorded as FAILED. False when the run was no longer startable.
     */
    boolean deliver(DistributionWork work);

    /** Records a failure of the whole run on its outbox event with a retry delay. */
    void fail(DistributionWork work, String code);
}
