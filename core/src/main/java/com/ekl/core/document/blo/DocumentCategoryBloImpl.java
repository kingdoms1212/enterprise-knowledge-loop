// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
// [S090] 2026-12-30 권한은 공통 BLO(AuthorizationBlo)로
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.document.blo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;
import com.ekl.core.document.dao.DocumentCategoryDao;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.document.dao.DocumentDao;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The model suggests a category for each parsed current version; a person confirms the document's category. The
 * suggestion never becomes the category by itself, and confirming a value other than the suggestion needs a reason.
 * Confirming is allowed to the people who may publish the document (uploader with upload role and WRITE, or a manager).
 */
@Component
class DocumentCategoryBloImpl implements DocumentCategoryBlo {
    static final int MAX_TEXT = 6000;
    private final DocumentCategoryDao dao;
    private final DocumentDao documents;
    private final AuditDao audit;
    private final ObjectProvider<DocumentCategoryPort> port;
    private final AuthorizationBlo authorization;
    private final DocumentLibraryBlo library;
    private final JsonMapper json;
    private final String prompt;

    DocumentCategoryBloImpl(DocumentCategoryDao dao, DocumentDao documents, AuditDao audit,
                            ObjectProvider<DocumentCategoryPort> port,
                            AuthorizationBlo authorization, DocumentLibraryBlo library, JsonMapper json,
                            @Value("${ekl.document-category.prompt:document-category-v1}") String prompt) {
        this.dao = dao;
        this.documents = documents;
        this.audit = audit;
        this.port = port;
        this.authorization = authorization;
        this.library = library;
        this.json = json;
        this.prompt = prompt;
    }

    @Override
    public Optional<DocumentCategory.Job> next(List<UUID> skipped) {
        return port.getIfAvailable() == null || prompt.isBlank() ? Optional.empty() : dao.next(skipped, MAX_TEXT);
    }

    @Override
    public DocumentCategoryPort.CategorySuggestion suggest(DocumentCategory.Job job) {
        var suggester = port.getIfAvailable();
        if (suggester == null) throw new IllegalStateException("AI_UNAVAILABLE");
        var suggestion = suggester.suggest(prompt, job.title(), job.text());
        // Core does not trust the model's output: the category and flags are checked again before storing.
        if (!DocumentCategoryPort.CATEGORIES.contains(suggestion.category()) || suggestion.flags() == null
                || !DocumentCategoryPort.FLAGS.containsAll(suggestion.flags())) {
            throw new IllegalStateException("AI_INVALID_RESPONSE");
        }
        return suggestion;
    }

    @Override
    public boolean store(DocumentCategory.Job job, DocumentCategoryPort.CategorySuggestion suggestion) {
        return dao.store(job, suggestion);
    }

    @Override
    public Optional<DocumentCategory.View> view(SessionContext session, UUID document, UUID ownerDepartment,
                                                boolean emergency) {
        boolean decide = !emergency && mayDecide(session, document, ownerDepartment);
        return dao.view(document).map(view -> new DocumentCategory.View(view.category(), view.decidedAt(),
                view.overrideReason(), view.suggestion(), decide));
    }

    @Override
    public DocumentCategory.View decide(SessionContext session, UUID document, DocumentCategory.Decision decision) {
        var category = decision.category();
        if (category == null || !DocumentCategoryPort.CATEGORIES.contains(category)
                || (decision.expected() != null && !DocumentCategoryPort.CATEGORIES.contains(decision.expected()))) {
            throw new UnprocessableException();
        }
        var department = documents.lockDepartment(session.organizationId(), document)
                .orElseThrow(() -> new NotFoundException());
        var read = authorization.checkRead(session, document, "DOCUMENT");
        if (!read.allowed() || read.emergency()) throw new NotFoundException();
        if (!mayDecide(session, document, department)) throw new ForbiddenException();
        var suggestion = dao.currentSuggestion(document).orElse(null);
        String reason = decision.reason() == null || decision.reason().isBlank() ? null : decision.reason().strip();
        if (reason != null && reason.length() > 500) throw new UnprocessableException();
        boolean override = suggestion != null && !suggestion.category().equals(category);
        // Like triage: a person may confirm another value than the AI's, but says why. Without a differing suggestion
        // no reason is kept, so the reason always explains a difference from the AI.
        if (override && reason == null) throw new UnprocessableException("REASON_REQUIRED");
        var before = dao.confirmed(document).orElse(null);
        if (!documents.decideCategory(document, category, decision.expected(), override ? reason : null, session.accountId())) {
            throw new ConflictException();
        }
        var after = new LinkedHashMap<String, Object>();
        after.put("category", category);
        after.put("suggested", suggestion == null ? null : suggestion.category());
        after.put("override", override);
        audit.record(AuditEvent.allow(session, "DOCUMENT_CATEGORY_DECIDE", "DOCUMENT", document)
                .beforeJson(write(before == null ? null : java.util.Map.of("category", before))).afterJson(write(after)));
        return dao.view(document).map(view -> new DocumentCategory.View(view.category(), view.decidedAt(),
                view.overrideReason(), view.suggestion(), true)).orElseThrow();
    }

    private boolean mayDecide(SessionContext session, UUID document, UUID department) {
        boolean manager = authorization.hasRole(session, "DOCUMENT_MANAGE", department)
                && authorization.check(session, document, "DOCUMENT", "DOCUMENT_MANAGE").allowed();
        boolean uploader = authorization.hasRole(session, "DOCUMENT_UPLOAD", department)
                && authorization.check(session, document, "DOCUMENT", "WRITE").allowed()
                && library.ownsDocument(session, document);
        return manager || uploader;
    }

    private String write(Object value) {
        return value == null ? null : json.writeValueAsString(value);
    }
}
