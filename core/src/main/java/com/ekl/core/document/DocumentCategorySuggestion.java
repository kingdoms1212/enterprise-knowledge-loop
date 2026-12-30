// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 문서 분류 제안(intake.document_category_suggestions) 한 줄
package com.ekl.core.document;

import java.time.OffsetDateTime;
import java.util.UUID;

/** The category the model suggested for one document version; it never becomes the category by itself. */
public record DocumentCategorySuggestion(UUID documentVersionId, UUID documentId, String category, String mode,
                                         OffsetDateTime createdAt) {
}
