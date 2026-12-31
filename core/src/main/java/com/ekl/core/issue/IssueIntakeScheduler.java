// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S108] 2027-01-01 일은 flow(IssueIntakeJobFlow)가, 스케줄러는 시각만
package com.ekl.core.issue;

import com.ekl.core.issue.flow.IssueIntakeJobFlow;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.voice.worker-enabled", matchIfMissing = true)
class IssueIntakeScheduler {
    private final IssueIntakeJobFlow jobs;

    IssueIntakeScheduler(IssueIntakeJobFlow jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${ekl.voice.poll-ms:1000}")
    public void poll() {
        jobs.processNext();
    }
}
