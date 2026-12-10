// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
package com.ekl.core.job.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.PendingTokens;
import com.ekl.core.job.blo.KeywordTokenBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KeywordTokenServiceImpl implements KeywordTokenService {
    private final KeywordTokenBlo tokens;

    KeywordTokenServiceImpl(KeywordTokenBlo tokens) {
        this.tokens = tokens;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PendingTokens> next(List<UUID> skipped) {
        return tokens.next(skipped);
    }

    @Override
    public Map<UUID, String> tokenize(PendingTokens pending) {
        return tokens.tokenize(pending);
    }

    @Override
    @Transactional
    public boolean complete(PendingTokens pending, Map<UUID, String> tokens) {
        return this.tokens.complete(pending, tokens);
    }
}
