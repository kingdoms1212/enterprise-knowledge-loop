// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 정해진 시각 작업은 서버 여러 대 중 한 대만(이름 잠금)
package com.ekl.framework.batch;

import com.ekl.framework.cluster.ClusterLocks;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Runs a batch job on one server at a time. Every server's trigger fires at the same time; the one that takes the
 * job's named lock runs it and the others skip it. With one server the lock is this process's and nothing changes.
 */
@Component
public class BatchRunner {
    private static final Logger log = LoggerFactory.getLogger(BatchRunner.class);
    private final ClusterLocks locks;
    private final ClusterSettings settings;

    public BatchRunner(ClusterLocks locks, ClusterSettings settings) {
        this.locks = locks;
        this.settings = settings;
    }

    /** Returns whether this server ran the job. */
    public boolean runOnce(BatchJob job) {
        boolean ran = locks.tryRun("batch:" + job.name(), settings.lock().lease(), job::run);
        if (!ran) log.info("batch job skipped, another server runs it name={}", job.name());
        return ran;
    }
}
