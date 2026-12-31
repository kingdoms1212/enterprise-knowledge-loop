// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 정해진 시각 작업은 서버 여러 대 중 한 대만(이름 잠금)
// [S104] 2027-01-01 BatchRunner 인터페이스의 구현으로 나눔, 작업은 이름으로 찾음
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
class ClusterBatchRunner implements BatchRunner {
    private static final Logger log = LoggerFactory.getLogger(ClusterBatchRunner.class);
    private final BatchJobs jobs;
    private final ClusterLocks locks;
    private final ClusterSettings settings;

    ClusterBatchRunner(BatchJobs jobs, ClusterLocks locks, ClusterSettings settings) {
        this.jobs = jobs;
        this.locks = locks;
        this.settings = settings;
    }

    @Override
    public boolean runOnce(String name) {
        var job = jobs.find(name).orElseThrow(() -> new IllegalStateException("no batch job named " + name));
        boolean ran = locks.tryRun("batch:" + job.name(), settings.lock().lease(), job::run);
        if (!ran) log.info("batch job skipped, another server runs it name={}", job.name());
        return ran;
    }
}
