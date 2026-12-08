// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.job.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.PendingVectors;
import com.ekl.core.job.dao.DocumentIndexDao;
import com.ekl.core.retrieval.TextEmbedding;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class VectorBackfillServiceImpl implements VectorBackfillService {
    private final DocumentIndexDao dao;
    private final TextEmbedding embedding;

    VectorBackfillServiceImpl(DocumentIndexDao dao, TextEmbedding embedding) {
        this.dao = dao;
        this.embedding = embedding;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PendingVectors> next(List<UUID> skipped) {
        return dao.nextPendingVectors(skipped);
    }

    @Override
    public Map<UUID, String> embed(PendingVectors pending) {
        var vectors = embedding.documents(pending.model(), pending.chunks().stream().map(Chunk::text).toList());
        var rows = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < pending.chunks().size(); i++) rows.put(pending.chunks().get(i).id(), vectors.get(i));
        return rows;
    }

    @Override
    @Transactional
    public boolean complete(PendingVectors pending, Map<UUID, String> vectors) {
        return dao.completeVectors(pending, vectors);
    }
}
