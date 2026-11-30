// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.document;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DocumentVersionSummary(UUID id, int versionNumber, String parseStatus, String publishState,
                                     OffsetDateTime createdAt) {
}
