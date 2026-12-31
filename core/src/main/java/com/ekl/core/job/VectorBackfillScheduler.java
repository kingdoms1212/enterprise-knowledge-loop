// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
// [S108] 2027-01-01 흐름(작업 받기 → 모델 호출 → 저장)은 flow로 옮기고 스케줄러는 시각만 정함
package com.ekl.core.job;

import com.ekl.core.job.flow.VectorBackfillFlow;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** When the work runs; the work itself (no transaction, each database step its own Service call) is the flow. */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class VectorBackfillScheduler {
    private final VectorBackfillFlow vectors;

    VectorBackfillScheduler(VectorBackfillFlow vectors) {
        this.vectors = vectors;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.vector-poll-ms:3000}")
    public void poll() {
        vectors.runNext();
    }
}
