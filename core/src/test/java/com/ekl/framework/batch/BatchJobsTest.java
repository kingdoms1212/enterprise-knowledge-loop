// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
package com.ekl.framework.batch;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BatchJobsTest {

    @Test
    void findsJobsByNameAndRejectsTwoWithTheSameName() {
        var jobs = new BatchJobs(List.of(job("no-reader-check", 2), job("knowledge-candidates", 5)));

        assertThat(jobs.names()).containsExactly("no-reader-check", "knowledge-candidates");
        assertThat(jobs.find("knowledge-candidates")).get().extracting(BatchJob::run).isEqualTo(5);
        assertThat(jobs.find("unknown")).isEmpty();
        assertThatThrownBy(() -> new BatchJobs(List.of(job("same", 1), job("same", 2))))
                .isInstanceOf(IllegalStateException.class);
    }

    private static BatchJob job(String name, int handled) {
        return new BatchJob() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public int run() {
                return handled;
            }
        };
    }
}
