// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession)
package com.ekl.core.document.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.CurrentSession;
import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;
import com.ekl.core.document.blo.DocumentCategoryBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Like graph extraction: read and store are short transactions, the model call holds no connection. */
@Service
class DocumentCategoryServiceImpl implements DocumentCategoryService {
    private final DocumentCategoryBlo categories;
    private final CurrentSession sessions;

    DocumentCategoryServiceImpl(DocumentCategoryBlo categories, CurrentSession sessions) {
        this.categories = categories;
        this.sessions = sessions;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DocumentCategory.Job> next(List<UUID> skipped) {
        return categories.next(skipped);
    }

    @Override
    public DocumentCategoryPort.CategorySuggestion suggest(DocumentCategory.Job job) {
        return categories.suggest(job);
    }

    @Override
    @Transactional
    public boolean store(DocumentCategory.Job job, DocumentCategoryPort.CategorySuggestion suggestion) {
        return categories.store(job, suggestion);
    }

    @Override
    @Transactional
    public DocumentCategory.View decide(RequestActor actor, UUID document, DocumentCategory.Decision decision) {
        return categories.decide(sessions.current(actor), document, decision);
    }
}
