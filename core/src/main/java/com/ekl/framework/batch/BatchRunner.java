// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 정해진 시각 작업은 서버 여러 대 중 한 대만(이름 잠금)
// [S104] 2027-01-01 인터페이스로 바꿈(구현 ClusterBatchRunner)
package com.ekl.framework.batch;

/**
 * Runs a batch job on one server at a time. Every server's trigger fires at the same time; the one that takes the
 * job's named lock runs it and the others skip it. With one server the lock is this process's and nothing changes.
 */
public interface BatchRunner {
    /** Runs the job of this {@link BatchJob#name()} if this server takes its lock. Returns whether this server ran it. */
    boolean runOnce(String name);
}
