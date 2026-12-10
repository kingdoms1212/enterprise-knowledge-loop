// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
package com.ekl.core.job;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.job.service.KeywordTokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fills Kiwi keyword tokens for revisions of a pipeline that indexes with Kiwi (chunk_config keyword = kiwi). The
 * revision becomes searchable (keyword_state READY) only when every chunk has its tokens. Kiwi runs in the AI
 * service with no transaction or lock held; a revision that fails is skipped for a while.
 */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class KeywordTokenScheduler {
    private static final Logger log = LoggerFactory.getLogger(KeywordTokenScheduler.class);
    private static final Duration BACKOFF = Duration.ofMinutes(2);
    private final KeywordTokenService tokens;
    private final Map<UUID, Instant> failed = new LinkedHashMap<>();

    KeywordTokenScheduler(KeywordTokenService tokens) {
        this.tokens = tokens;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.vector-poll-ms:3000}")
    public void poll() {
        var now = Instant.now();
        failed.values().removeIf(until -> until.isBefore(now));
        List<UUID> skipped = List.copyOf(failed.keySet());
        tokens.next(skipped).ifPresent(pending -> {
            try {
                tokens.complete(pending, tokens.tokenize(pending));
            } catch (RuntimeException failure) {
                failed.put(pending.revision(), now.plus(BACKOFF));
                log.warn("keyword tokens failed revision={} reason={}", pending.revision(), failure.getMessage());
            }
        });
    }
}
