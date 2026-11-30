// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.common.document;

import java.util.UUID;

public record DocumentSummary(UUID id, String title, UUID ownerDepartmentId, UUID folderId,
                              UUID currentVersionId, Integer versionNumber, String parseStatus, long rowVersion) {
}
