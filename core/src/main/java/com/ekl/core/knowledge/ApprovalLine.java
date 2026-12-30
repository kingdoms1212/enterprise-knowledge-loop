// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 지식 결재선(knowledge.approval_lines) 한 줄
package com.ekl.core.knowledge;

import java.util.UUID;

/** One approval line of a knowledge version: its number, drafter and where it stands. */
public record ApprovalLine(UUID id, UUID organizationId, UUID versionId, int lineNo, String state, long rowVersion) {
}
