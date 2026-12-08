// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.job;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.job.service.VectorBackfillService;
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
    private final Map<UUID, Instant> failed = new LinkedHashMap<>();

    VectorBackfillScheduler(VectorBackfillService vectors) {
        this.vectors = vectors;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.vector-poll-ms:3000}")
    public void poll() {
        var now = Instant.now();
        failed.values().removeIf(until -> until.isBefore(now));
        List<UUID> skipped = List.copyOf(failed.keySet());
        vectors.next(skipped).ifPresent(pending -> {
            try {
                vectors.complete(pending, vectors.embed(pending));
            } catch (RuntimeException failure) {
                failed.put(pending.revision(), now.plus(BACKOFF));
                log.warn("vector backfill failed revision={} reason={}", pending.revision(), failure.getMessage());
            }
        });
    }
}
