// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 작업 대기열(ops.outbox) 한 줄
package com.ekl.common.support;

import java.util.UUID;

/** One row of the job queue {@code ops.outbox} (an event waiting for, running in or done by a worker). */
public record OutboxEvent(UUID eventId, String aggregateType, UUID aggregateId, String eventType, String state,
                          int attempts) {
}
