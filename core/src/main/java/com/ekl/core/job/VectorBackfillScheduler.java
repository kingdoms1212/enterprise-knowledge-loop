// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
package com.ekl.core.job;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.ekl.core.job.service.VectorBackfillService;
import com.ekl.framework.cluster.ClusterMarks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fills model vectors (bge-m3) for index revisions that were published keyword-only. Until a revision is filled,
 * search uses its keyword index and marks answers degraded. A revision whose embedding fails is skipped for a while
 * so one bad document cannot block the others.
 */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class VectorBackfillScheduler {
    private static final Logger log = LoggerFactory.getLogger(VectorBackfillScheduler.class);
    private static final Duration BACKOFF = Duration.ofMinutes(2);
    private final VectorBackfillService vectors;
    private static final Duration LEASE = Duration.ofMinutes(10);
    private final RevisionClaims claims;

    VectorBackfillScheduler(VectorBackfillService vectors, ClusterMarks marks) {
        this.vectors = vectors;
        this.claims = new RevisionClaims(marks, "vector", LEASE);
    }

    @Scheduled(fixedDelayString = "${ekl.ai.vector-poll-ms:3000}")
    public void poll() {
        claims.next(vectors::next, pending -> pending.revision()).ifPresent(pending -> {
            try {
                vectors.complete(pending, vectors.embed(pending));
                claims.done(pending.revision());
            } catch (RuntimeException failure) {
                claims.failed(pending.revision(), BACKOFF);
                log.warn("vector backfill failed revision={} reason={}", pending.revision(), failure.getMessage());
            }
        });
    }
}
