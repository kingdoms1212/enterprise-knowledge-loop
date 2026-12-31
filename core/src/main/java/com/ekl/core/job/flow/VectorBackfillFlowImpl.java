// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
// [S108] 2027-01-01 스케줄러와 BLO에서 흐름과 모델 호출을 옮김(모델은 flow가 포트로 직접)
package com.ekl.core.job.flow;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.PendingVectors;
import com.ekl.core.job.RevisionClaims;
import com.ekl.core.job.service.VectorBackfillService;
import com.ekl.core.retrieval.TextEmbedding;
import com.ekl.framework.cluster.ClusterMarks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class VectorBackfillFlowImpl implements VectorBackfillFlow {
    private static final Logger log = LoggerFactory.getLogger(VectorBackfillFlowImpl.class);
    private static final Duration BACKOFF = Duration.ofMinutes(2);
    private static final Duration LEASE = Duration.ofMinutes(10);
    private final VectorBackfillService vectors;
    private final TextEmbedding embedding;
    private final RevisionClaims claims;

    VectorBackfillFlowImpl(VectorBackfillService vectors, TextEmbedding embedding, ClusterMarks marks) {
        this.vectors = vectors;
        this.embedding = embedding;
        this.claims = new RevisionClaims(marks, "vector", LEASE);
    }

    @Override
    public boolean runNext() {
        var next = claims.next(vectors::next, pending -> pending.revision());
        if (next.isEmpty()) return false;
        var pending = next.get();
        try {
            vectors.complete(pending, embed(pending));
            claims.done(pending.revision());
        } catch (RuntimeException failure) {
            claims.failed(pending.revision(), BACKOFF);
            log.warn("vector backfill failed revision={} reason={}", pending.revision(), failure.getMessage());
        }
        return true;
    }

    @Override
    public Map<UUID, String> embed(PendingVectors pending) {
        var vectors = embedding.documents(pending.model(), pending.chunks().stream().map(Chunk::text).toList());
        var rows = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < pending.chunks().size(); i++) rows.put(pending.chunks().get(i).id(), vectors.get(i));
        return rows;
    }
}
