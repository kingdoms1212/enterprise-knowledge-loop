// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
// [S108] 2027-01-01 모델 호출은 flow로(DocumentCategoryFlow), 모델 답 검사는 저장 단계(store)에서
package com.ekl.core.document.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;

public interface DocumentCategoryBlo {
    Optional<DocumentCategory.Job> next(List<UUID> skipped);

    boolean store(DocumentCategory.Job job, DocumentCategoryPort.CategorySuggestion suggestion);

    /** The category part of a document a caller may already read (the caller checked read permission). */
    Optional<DocumentCategory.View> view(SessionContext session, UUID document, UUID ownerDepartment, boolean emergency);

    DocumentCategory.View decide(SessionContext session, UUID document, DocumentCategory.Decision decision);
}
