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
import com.ekl.framework.service.BaseService;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** The document object's Service: the base reads (BaseService) and the document's own commands, detail and library screens. */
public interface DocumentService extends BaseService<DocumentRow> {
    Optional<DocumentDetail> findDocument(String sessionId, UUID accountId, UUID documentId);

    CursorPage<DocumentLibrary.DocumentRow> listDocuments(RequestActor actor, DocumentLibrary.View view,
                                                           UUID folder, String cursor, int limit);
    CursorPage<DocumentLibrary.FolderRow> listFolders(RequestActor actor, UUID department, UUID parent,
                                                       String cursor, int limit);
    DocumentLibrary.Capabilities capabilities(RequestActor actor);

    RegistrationPolicyPreview preview(RequestActor actor, DocumentChange.PolicyPreview input);
    CommandResult create(RequestActor actor, String key, DocumentChange.Create input);

    CommandResult addVersion(RequestActor actor, UUID id, String key, Long version, DocumentChange.File file);

    CommandResult publish(RequestActor actor, UUID id, UUID revision, String key, Long version);

    CommandResult unpublish(RequestActor actor, UUID id, UUID revision, Long expectedVersion);

    CommandResult retire(RequestActor actor, UUID id, DocumentChange.Retire input);
}
