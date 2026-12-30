// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S010] 2026-11-29 문서 게시·회수 권한을 선택 발령 기준으로 판정
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S060] 2026-12-09 DAO 대신 DocumentLibraryBlo 사용 (계층 규칙)
// [S082] 2026-12-30 문서 성격(AI 제안과 사람 확정)을 상세에 함께
// [S090] 2026-12-30 Service는 BLO만 조합(다른 Service 호출 없앰), 세션은 입구에서
package com.ekl.core.document.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.blo.AclBlo;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.blo.DocumentBlo;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.blo.AuditBlo;
import com.ekl.core.document.DocumentDetail;
import com.ekl.core.document.blo.DocumentCategoryBlo;
import com.ekl.core.document.blo.DocumentLibraryBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class DocumentAccessServiceImpl implements DocumentAccessService {
    private final CurrentSession sessions;
    private final AuthorizationBlo authorization;
    private final DocumentBlo documents;
    private final AclBlo policies;
    private final AuditBlo audit;
    private final DocumentLibraryBlo library;
    private final DocumentCategoryBlo categories;

    DocumentAccessServiceImpl(CurrentSession sessions, AuthorizationBlo authorization, DocumentBlo documents,
                              AclBlo policies, AuditBlo audit, DocumentLibraryBlo library,
                              DocumentCategoryBlo categories) {
        this.sessions = sessions;
        this.authorization = authorization;
        this.documents = documents;
        this.policies = policies;
        this.audit = audit;
        this.library = library;
        this.categories = categories;
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Optional<DocumentDetail> findDocument(String sessionId, UUID accountId, UUID documentId) {
        var session = sessions.current(sessionId, accountId);
        var decision = authorization.checkRead(session, documentId, "DOCUMENT");
        var scope = decision.scope();
        var detail = decision.allowed() ? documents.findReadable(documentId, scope).flatMap(document ->
                policies.findReadable(documentId, scope).map(policy -> new DocumentDetail(document,
                        documents.findReadableVersions(documentId, scope),
                        new DocumentDetail.PolicySummary(policy.origin(), policy.classificationLevel()),
                        actions(session, document, decision.emergency()),
                        decision.emergency() ? library.emergencyUntil(session, documentId).orElse(null) : null,
                        categories.view(session, documentId, document.ownerDepartmentId(), decision.emergency())
                                .orElse(null))))
                : Optional.<DocumentDetail>empty();
        var action = detail.isPresent() && decision.emergency() ? "EMERGENCY_READ" : "READ";
        var reason = decision.allowed() && detail.isEmpty() ? "RESOURCE_NOT_FOUND" : decision.reasonCode();
        audit.recordAccess(new ResourceAccessAudit(session, decision.personId(), documentId, "DOCUMENT",
                action, detail.isPresent(), reason, scope == null ? null : scope.policyRevision()));
        return detail;
    }

    private DocumentDetail.Actions actions(SessionContext session, DocumentSummary document, boolean emergency) {
        if (emergency) {
            return new DocumentDetail.Actions(false, false, false);
        }
        var department = document.ownerDepartmentId();
        var manager = authorization.hasRole(session, "DOCUMENT_MANAGE", department);
        var upload = authorization.hasRole(session, "DOCUMENT_UPLOAD", department)
                && authorization.check(session, document.id(), "DOCUMENT", "WRITE").allowed();
        var retire = manager && authorization.check(session, document.id(), "DOCUMENT", "DOCUMENT_MANAGE").allowed();
        return new DocumentDetail.Actions(upload, retire || (upload && library.ownsDocument(session, document.id())), retire);
    }
}
