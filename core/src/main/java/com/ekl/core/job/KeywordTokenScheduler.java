// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
package com.ekl.core.job;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.ekl.core.job.service.KeywordTokenService;
import com.ekl.framework.cluster.ClusterMarks;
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
    private static final Duration LEASE = Duration.ofMinutes(10);
    private final RevisionClaims claims;

    KeywordTokenScheduler(KeywordTokenService tokens, ClusterMarks marks) {
        this.tokens = tokens;
        this.claims = new RevisionClaims(marks, "tokens", LEASE);
    }

    @Scheduled(fixedDelayString = "${ekl.ai.vector-poll-ms:3000}")
    public void poll() {
        claims.next(tokens::next, pending -> pending.revision()).ifPresent(pending -> {
            try {
                tokens.complete(pending, tokens.tokenize(pending));
                claims.done(pending.revision());
            } catch (RuntimeException failure) {
                claims.failed(pending.revision(), BACKOFF);
                log.warn("keyword tokens failed revision={} reason={}", pending.revision(), failure.getMessage());
            }
        });
    }
}
