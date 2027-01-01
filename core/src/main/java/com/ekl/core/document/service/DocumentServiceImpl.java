// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S010] 2026-11-29 문서 게시·회수 권한을 선택 발령 기준으로 판정
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S060] 2026-12-09 DAO 대신 DocumentLibraryBlo 사용 (계층 규칙)
// [S082] 2026-12-30 문서 성격(AI 제안과 사람 확정)을 상세에 함께
// [S090] 2026-12-30 Service는 BLO만 조합(다른 Service 호출 없앰), 세션은 입구에서
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S107] 2027-01-01 문서 객체별 Service 하나로(DocumentService·DocumentService·DocumentService를 묶음), 기본 조회는 BaseService
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.document.service;

import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.acl.blo.AclBlo;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.blo.AuditBlo;
import com.ekl.common.document.DocumentChange;
import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.blo.DocumentBlo;
import com.ekl.common.document.blo.DocumentCommandBlo;
import com.ekl.core.document.DocumentDetail;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.core.document.blo.DocumentCategoryBlo;
import com.ekl.core.document.blo.DocumentLibraryBlo;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.service.BaseServiceImpl;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class DocumentServiceImpl extends BaseServiceImpl<DocumentRow, DocumentBlo> implements DocumentService {
    private final AuthorizationBlo authorization;
    private final AclBlo policies;
    private final AuditBlo audit;
    private final DocumentLibraryBlo library;
    private final DocumentCategoryBlo categories;
    private final DocumentCommandBlo commands;

    DocumentServiceImpl(CurrentSession sessions, DocumentBlo blo, AuthorizationBlo authorization, AclBlo policies,
                        AuditBlo audit, DocumentLibraryBlo library, DocumentCategoryBlo categories,
                        DocumentCommandBlo commands) {
        super(sessions, blo);
        this.authorization = authorization;
        this.policies = policies;
        this.audit = audit;
        this.library = library;
        this.categories = categories;
        this.commands = commands;
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Optional<DocumentDetail> findDocument(String sessionId, UUID accountId, UUID documentId) {
        var session = sessions().current(sessionId, accountId);
        var decision = authorization.checkRead(session, documentId, "DOCUMENT");
        var scope = decision.scope();
        var detail = decision.allowed() ? blo.findReadable(documentId, scope).flatMap(document ->
                policies.findReadable(documentId, scope).map(policy -> new DocumentDetail(document,
                        blo.findReadableVersions(documentId, scope),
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

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<DocumentLibrary.DocumentRow> listDocuments(RequestActor actor, DocumentLibrary.View view,
                                                                  UUID folder, String cursor, int limit) {
        return library.listDocuments(session(actor), view, folder, cursor, limit);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<DocumentLibrary.FolderRow> listFolders(RequestActor actor, UUID department, UUID parent,
                                                              String cursor, int limit) {
        return library.listFolders(session(actor), department, parent, cursor, limit);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DocumentLibrary.Capabilities capabilities(RequestActor actor) {
        return library.capabilities(session(actor));
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public RegistrationPolicyPreview preview(RequestActor actor, DocumentChange.PolicyPreview input) {
        return commands.preview(session(actor), input);
    }

    @Override
    public CommandResult create(RequestActor actor, String key, DocumentChange.Create input) {
        return commands.create(session(actor), key, input);
    }

    @Override
    public CommandResult addVersion(RequestActor actor, UUID id, String key, Long version, DocumentChange.File file) {
        return commands.addVersion(session(actor), id, key, version, file);
    }

    @Override
    public CommandResult publish(RequestActor actor, UUID id, UUID revision, String key, Long version) {
        return commands.publish(session(actor), id, revision, key, version);
    }

    @Override
    public CommandResult unpublish(RequestActor actor, UUID id, UUID revision, Long expectedVersion) {
        return commands.unpublish(session(actor), id, revision, expectedVersion);
    }

    @Override
    public CommandResult retire(RequestActor actor, UUID id, DocumentChange.Retire input) {
        return commands.retire(session(actor), id, input);
    }
}
