// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 로그인 실패 기록(iam.login_attempts) 한 줄
package com.ekl.common.auth;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Failed sign-ins per subject (no id or row version: one row per organization and subject hash). */
public record LoginAttempt(UUID organizationId, int failures, OffsetDateTime lockedUntil) {
}
