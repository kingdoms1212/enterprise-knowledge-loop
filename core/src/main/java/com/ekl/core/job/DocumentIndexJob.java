// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.job;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.retrieval.EmbeddingModel;

public final class DocumentIndexJob {
    private DocumentIndexJob() {
    }
    public record Source(UUID organization, UUID version, UUID acl, long revision, long epoch,
                         byte[] policyHash, UUID pipeline, String parsedSegments) {
        public Source withPipeline(UUID candidate) {
            return new Source(organization, version, acl, revision, epoch, policyHash, candidate, parsedSegments);
        }
    }

    public record Chunk(UUID id, int ordinal, String text, Map<String, Integer> locator) {
    }

    /** An index revision whose chunks still need model vectors (see VectorBackfillScheduler). */
    public record PendingVectors(UUID revision, EmbeddingModel model, List<Chunk> chunks) {
    }

    /** [S063] Chunks of a Kiwi pipeline revision waiting for keyword tokens. */
    public record PendingTokens(UUID revision, List<Chunk> chunks) {
    }
}
