// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: VOC 접수 작업의 대기열 임대(작업 표의 소유 DAO가 돌려줌)
package com.ekl.common.support;

import java.util.UUID;

/** A job this server leased from the queue: its aggregate, lease and attempts so far (this one included). */
public record OutboxLease(UUID id, UUID aggregateId, UUID lease, int attempts, int maxAttempts) {
}
