// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession)
package com.ekl.core.document.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.CurrentSession;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.core.document.LibraryPage;
import com.ekl.core.document.blo.DocumentLibraryBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class DocumentLibraryServiceImpl implements DocumentLibraryService {
    private final CurrentSession sessions;
    private final DocumentLibraryBlo blo;

    DocumentLibraryServiceImpl(CurrentSession sessions, DocumentLibraryBlo blo) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    public LibraryPage<DocumentLibrary.DocumentRow> listDocuments(RequestActor actor, DocumentLibrary.View view,
                                                                  UUID folder, String cursor, int limit) {
        return blo.listDocuments(sessions.current(actor), view, folder, cursor, limit);
    }

    @Override
    public LibraryPage<DocumentLibrary.FolderRow> listFolders(RequestActor actor, UUID department, UUID parent,
                                                              String cursor, int limit) {
        return blo.listFolders(sessions.current(actor), department, parent, cursor, limit);
    }

    @Override
    public DocumentLibrary.Capabilities capabilities(RequestActor actor) {
        return blo.capabilities(sessions.current(actor));
    }
}
