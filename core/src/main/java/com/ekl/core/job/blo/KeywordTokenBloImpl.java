// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
package com.ekl.core.job.blo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.ai.RetrievalModelPort;
import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.PendingTokens;
import com.ekl.core.job.dao.DocumentIndexDao;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class KeywordTokenBloImpl implements KeywordTokenBlo {
    /** The AI service takes at most 64 texts per call. */
    private static final int BATCH = 64;
    private final DocumentIndexDao dao;
    private final ObjectProvider<RetrievalModelPort> models;

    KeywordTokenBloImpl(DocumentIndexDao dao, ObjectProvider<RetrievalModelPort> models) {
        this.dao = dao;
        this.models = models;
    }

    @Override
    public Optional<PendingTokens> next(List<UUID> skipped) {
        return dao.nextPendingTokens(skipped);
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

    @Override
    public boolean complete(PendingTokens pending, Map<UUID, String> tokens) {
        return dao.completeTokens(pending, tokens);
    }
}
