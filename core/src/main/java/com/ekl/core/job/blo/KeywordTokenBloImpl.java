// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
// [S108] 2027-01-01 모델 호출은 flow로(KeywordTokenFlow), 여기는 받기·저장만
package com.ekl.core.job.blo;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.PendingTokens;
import com.ekl.core.job.dao.DocumentIndexDao;
import org.springframework.stereotype.Component;

@Component
class KeywordTokenBloImpl implements KeywordTokenBlo {
    private final DocumentIndexDao dao;

    KeywordTokenBloImpl(DocumentIndexDao dao) {
        this.dao = dao;
    }

    @Override
    public Optional<PendingTokens> next(List<UUID> skipped) {
        return dao.nextPendingTokens(skipped);
    }

    @Override
    public boolean complete(PendingTokens pending, Map<UUID, String> tokens) {
        return dao.completeTokens(pending, tokens);
    }
}
