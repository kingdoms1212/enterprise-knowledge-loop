// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.time.Duration;

/**
 * Named locks held across servers, for work that one server should do at a time and that does not change data in the
 * same transaction (scheduled checks, background pollers). Locks that must commit with data stay PostgreSQL advisory
 * locks.
 */
public interface ClusterLocks {

    /**
     * Runs {@code work} if no server holds {@code name}; otherwise skips it.
     *
     * @param lease released after this even if the holder never returns
     * @return whether the work ran
     */
    boolean tryRun(String name, Duration lease, Runnable work);
}
