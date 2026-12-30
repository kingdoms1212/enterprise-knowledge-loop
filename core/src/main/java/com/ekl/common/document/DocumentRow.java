// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: intake.documents 한 행
package com.ekl.common.document;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A row of intake.documents as the base queries read it (disposed rows are never read). */
public record DocumentRow(UUID id, String title, UUID ownerDepartmentId, UUID folderId, UUID currentVersionId,
                          UUID publishedVersionId, long rowVersion, OffsetDateTime createdAt, String category,
                          OffsetDateTime disposedAt) {
}
