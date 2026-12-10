// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 토큰을 트랜잭션 밖에서 채움
package com.ekl.core.job.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.PendingTokens;

public interface KeywordTokenService {
    Optional<PendingTokens> next(List<UUID> skipped);

    /** Calls Kiwi in the AI service. Runs outside any transaction so no lock is held while it works. */
    Map<UUID, String> tokenize(PendingTokens pending);

    boolean complete(PendingTokens pending, Map<UUID, String> tokens);
}
