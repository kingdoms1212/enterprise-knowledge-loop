// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue;

import com.ekl.core.issue.service.IssueIntakeJobService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.voice.worker-enabled", matchIfMissing = true)
class IssueIntakeScheduler {
    private final IssueIntakeJobService jobs;

    IssueIntakeScheduler(IssueIntakeJobService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${ekl.voice.poll-ms:1000}")
    public void poll() {
        jobs.processNext();
    }
}
