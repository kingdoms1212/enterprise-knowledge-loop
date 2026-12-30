// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.common.support;

import java.util.UUID;

/**
 * A claimed outbox job. {@code pipeline} is set only for candidate index jobs: they build an index revision with that
 * pipeline next to the active one and never publish it.
 */
public record DocumentOutboxJob(UUID id, UUID document, UUID version, UUID lease, int attempts,
                               int maxAttempts, boolean exhausted, UUID pipeline) {
    public record Input(String blob, String mime, byte[] hash) {
    }
}
