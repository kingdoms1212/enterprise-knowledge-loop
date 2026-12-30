// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
package com.ekl.core.document.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;

public interface DocumentCategoryDao {
    /** The oldest parsed current version of a live document without a suggestion, its text cut at maxText. */
    Optional<DocumentCategory.Job> next(List<UUID> skipped, int maxText);

    /** Stores the suggestion; false when the version is no longer current or already has one. */
    boolean store(DocumentCategory.Job job, DocumentCategoryPort.CategorySuggestion suggestion);

    /** The owner department of a live document of the organization, its row locked until the transaction ends. */
    Optional<UUID> lockDepartment(UUID organization, UUID document);

    Optional<String> confirmed(UUID document);

    Optional<DocumentCategory.Suggestion> currentSuggestion(UUID document);

    Optional<DocumentCategory.View> view(UUID document);

    /** Sets the category if it is still {@code expected}; false when someone changed it meanwhile. */
    boolean decide(UUID document, String category, String expected, String overrideReason, UUID actor);

    void audit(SessionContext session, UUID document, String before, String after);
}
