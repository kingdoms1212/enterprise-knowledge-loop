// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S090] 2026-12-30 받는 사람마다의 저장점(NESTED)을 Service로: BLO는 트랜잭션을 열지 않음
package com.ekl.core.distribution.blo;

import java.util.List;
import java.util.Optional;

import com.ekl.core.distribution.DistributionRecipient;
import com.ekl.core.distribution.DistributionWork;

/**
 * Delivering one distribution, step by step. The Service opens the transaction and a savepoint per recipient, so a
 * failure for one recipient is rolled back alone and recorded, and a redelivery can target only that recipient.
 */
public interface DistributionDeliveryBlo {
    Optional<DistributionWork> next();

    /** Locks the work and the distribution; empty when another worker took it or it is no longer ready. */
    Optional<List<DistributionRecipient>> start(DistributionWork work);

    /** The recipient can read the version now (normal grant, not emergency access). */
    boolean readable(DistributionWork work, DistributionRecipient recipient);

    void deliverTo(DistributionWork work, DistributionRecipient recipient);

    void failRecipient(DistributionWork work, DistributionRecipient recipient, String error);

    void finish(DistributionWork work);

    void fail(DistributionWork work, String code);
}
