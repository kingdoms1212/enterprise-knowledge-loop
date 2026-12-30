// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: knowledge.index_revisions 한 줄(DAO 안에 있던 행 레코드를 도메인 패키지로)
package com.ekl.core.job;

import java.util.UUID;

/** An index revision (system table: no organization column, no row version). */
public record IndexRevision(UUID id, UUID versionId, UUID documentId, String vectorState, String keywordState, Boolean ready) {
}
