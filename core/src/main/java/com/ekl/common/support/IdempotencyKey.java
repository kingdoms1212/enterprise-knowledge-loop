// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 중복 방지 키(ops.idempotency_keys) 한 줄
package com.ekl.common.support;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A command's idempotency key: actor, operation and key; the actor's own row, so no organization column. */
public record IdempotencyKey(UUID actorId, String operation, String idemKey, byte[] requestHash, String state,
                             Integer responseStatus, OffsetDateTime expiresAt) {
}
