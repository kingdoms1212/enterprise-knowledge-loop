// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
package com.ekl.framework.batch;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

/** Every periodic job by name. The batch trigger API that Airflow will call (next step) looks jobs up here. */
@Component
public class BatchJobs {
    private final Map<String, BatchJob> jobs = new LinkedHashMap<>();

    public BatchJobs(List<BatchJob> jobs) {
        for (var job : jobs) {
            if (this.jobs.putIfAbsent(job.name(), job) != null) {
                throw new IllegalStateException("two batch jobs named " + job.name());
            }
        }
    }

    public Optional<BatchJob> find(String name) {
        return Optional.ofNullable(jobs.get(name));
    }

    public List<String> names() {
        return List.copyOf(jobs.keySet());
    }
}
