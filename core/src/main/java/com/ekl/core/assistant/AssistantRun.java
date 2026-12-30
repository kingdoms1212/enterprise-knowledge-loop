// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: ops.assistant_runs 한 줄(DAO 안에 있던 행 레코드를 도메인 패키지로)
package com.ekl.core.assistant;

import java.util.UUID;

/** One assistant run; only its starter sees it, so READ does not filter it. */
public record AssistantRun(UUID id, UUID organizationId, UUID issueId, UUID actorAccountId, String state, int steps) {
}
