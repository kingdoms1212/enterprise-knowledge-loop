// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

/** A slot pool is full: its queue is at the limit or the wait ran out. Callers answer 503 with a retry hint. */
public class ClusterBusyException extends RuntimeException {
    private final String pool;

    public ClusterBusyException(String pool, String reason) {
        super("cluster pool " + pool + " busy: " + reason);
        this.pool = pool;
    }

    public String pool() {
        return pool;
    }
}
