// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
// [S108] 2027-01-01 흐름(작업 받기 → 모델 호출 → 저장)은 flow로 옮기고 스케줄러는 시각만 정함
package com.ekl.core.job;

import com.ekl.core.job.flow.GraphExtractionFlow;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** When the work runs; the work itself (no transaction, each database step its own Service call) is the flow. */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class GraphExtractionScheduler {
    private final GraphExtractionFlow graphs;

    GraphExtractionScheduler(GraphExtractionFlow graphs) {
        this.graphs = graphs;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.graph-poll-ms:5000}")
    public void poll() {
        graphs.runNext();
    }
}
