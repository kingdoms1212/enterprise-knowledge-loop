// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
// [S108] 2027-01-01 스케줄러와 BLO에서 흐름과 모델 호출을 옮김(모델은 flow가 포트로 직접)
package com.ekl.core.job.flow;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.ai.RetrievalModelPort;
import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.PendingTokens;
import com.ekl.core.job.RevisionClaims;
import com.ekl.core.job.service.KeywordTokenService;
import com.ekl.framework.cluster.ClusterMarks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class KeywordTokenFlowImpl implements KeywordTokenFlow {
    private static final Logger log = LoggerFactory.getLogger(KeywordTokenFlowImpl.class);
    private static final Duration BACKOFF = Duration.ofMinutes(2);
    private static final Duration LEASE = Duration.ofMinutes(10);
    /** The AI service takes at most 64 texts per call. */
    private static final int BATCH = 64;
    private final KeywordTokenService tokens;
    private final ObjectProvider<RetrievalModelPort> models;
    private final RevisionClaims claims;

    KeywordTokenFlowImpl(KeywordTokenService tokens, ObjectProvider<RetrievalModelPort> models, ClusterMarks marks) {
        this.tokens = tokens;
        this.models = models;
        this.claims = new RevisionClaims(marks, "tokens", LEASE);
    }

    @Override
    public boolean runNext() {
        var next = claims.next(tokens::next, pending -> pending.revision());
        if (next.isEmpty()) return false;
        var pending = next.get();
        try {
            tokens.complete(pending, tokenize(pending));
            claims.done(pending.revision());
        } catch (RuntimeException failure) {
            claims.failed(pending.revision(), BACKOFF);
            log.warn("keyword tokens failed revision={} reason={}", pending.revision(), failure.getMessage());
        }
        return true;
    }

    @Override
    public Map<UUID, String> tokenize(PendingTokens pending) {
        var port = models.getIfAvailable();
        if (port == null) throw new IllegalStateException("AI service is not configured");
        var rows = new LinkedHashMap<UUID, String>();
        var chunks = pending.chunks();
        for (int start = 0; start < chunks.size(); start += BATCH) {
            var batch = chunks.subList(start, Math.min(start + BATCH, chunks.size()));
            var tokens = port.tokenize(batch.stream().map(Chunk::text).toList()).tokens();
            for (int i = 0; i < batch.size(); i++) rows.put(batch.get(i).id(), tokens.get(i));
        }
        return rows;
    }
}
