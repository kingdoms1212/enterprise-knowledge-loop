// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
package com.ekl.core.job;

import java.util.UUID;

public record DocumentOutboxJob(UUID id, UUID document, UUID version, UUID lease, int attempts,
                               int maxAttempts, boolean exhausted) {
    public record Input(String blob, String mime, byte[] hash) {
    }
}
