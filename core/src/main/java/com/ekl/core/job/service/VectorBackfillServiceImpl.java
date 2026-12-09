// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
package com.ekl.core.job.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.PendingVectors;
import com.ekl.core.job.blo.VectorBackfillBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class VectorBackfillServiceImpl implements VectorBackfillService {
    private final VectorBackfillBlo vectors;

    VectorBackfillServiceImpl(VectorBackfillBlo vectors) {
        this.vectors = vectors;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PendingVectors> next(List<UUID> skipped) {
        return vectors.next(skipped);
    }

    @Override
    public Map<UUID, String> embed(PendingVectors pending) {
        return vectors.embed(pending);
    }

    @Override
    @Transactional
    public boolean complete(PendingVectors pending, Map<UUID, String> vectors) {
        return this.vectors.complete(pending, vectors);
    }
}
