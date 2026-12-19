// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

/**
 * Slots counted across servers, such as the generation slots (1 running, 8 waiting) that today each AI service and
 * gateway process counts on its own.
 */
public interface ClusterPermits {

    /**
     * Takes a slot of {@code pool}, waiting in its queue up to the pool's wait.
     *
     * @throws ClusterBusyException when the queue is full or the wait runs out
     */
    Permit acquire(String name, ClusterSettings.Pool pool);

    /** A held slot; closing it gives the slot back. Closing twice is harmless. */
    interface Permit extends AutoCloseable {
        @Override
        void close();
    }
}
