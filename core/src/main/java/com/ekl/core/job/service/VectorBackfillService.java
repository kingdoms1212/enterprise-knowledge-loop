// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.job.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.PendingVectors;

public interface VectorBackfillService {
    Optional<PendingVectors> next(List<UUID> skipped);

    /** Calls the embedding model. Runs outside any transaction so no lock is held while the model works. */
    Map<UUID, String> embed(PendingVectors pending);

    boolean complete(PendingVectors pending, Map<UUID, String> vectors);
}
