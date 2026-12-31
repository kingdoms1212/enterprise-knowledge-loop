// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 받기(Service) → 발송(Service) → 실패면 기록(Service)
package com.ekl.core.distribution.flow;

/** One distribution run: no transaction here; each step is its own Service call. */
public interface DistributionDeliveryFlow {
    /**
     * Delivers the oldest ready distribution. A failure of the whole run is recorded on its outbox event with a retry
     * delay so later distributions are not blocked behind it. False when none was ready.
     */
    boolean deliverNext();
}
