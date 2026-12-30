// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.core.knowledge;

import java.util.UUID;

public record KnowledgeVersionSummary(UUID id, UUID knowledgeId, @com.ekl.framework.dao.Column("version_no") int versionNumber, String kind, String state) {
}
