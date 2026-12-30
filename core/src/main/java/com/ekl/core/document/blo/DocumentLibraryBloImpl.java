// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S090] 2026-12-30 목록을 권한 조건 붙인 SQL 한 번으로(후보마다 판정·조회하던 N+1 없앰), Service 대신 공통 BLO
package com.ekl.core.document.blo;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.page.PageCursor;
import com.ekl.core.document.dao.DocumentLibraryDao;
import com.ekl.core.document.DocumentLibraryCursor;
import org.springframework.stereotype.Component;

/**
 * The library lists. Core turns the user's READ rights into one SQL filter (the same ACL id sets the search uses), so
 * a page is one query: no per-candidate permission check and summary read. Emergency access never lists a resource.
 */
@Component
class DocumentLibraryBloImpl implements DocumentLibraryBlo {
    private final DocumentLibraryDao dao;
    private final AuthorizationBlo authorization;

    DocumentLibraryBloImpl(DocumentLibraryDao dao, AuthorizationBlo authorization) {
        this.dao = dao;
        this.authorization = authorization;
    }

    @Override
    public CursorPage<DocumentLibrary.DocumentRow> listDocuments(SessionContext session, DocumentLibrary.View view,
                                                                   UUID folder, String cursor, int limit) {
        PageCursor.limit(limit);
        var after = decodeDocumentCursor(cursor);
        var department = dao.department(session).orElse(null);
        if (department == null || !authorization.hasRole(session, "READ", department) || !readableFolder(session, folder)) {
            return CursorPage.empty();
        }
        // One row more than the page tells whether a next page exists.
        var rows = dao.documents(session, department, view, folder, after, limit + 1, authorization.readFilter(session));
        return CursorPage.of(rows, limit, row -> new DocumentLibrary.DocumentRow(row.document(), row.classificationLevel(),
                row.policyOrigin(), row.updatedAt()), row -> PageCursor.encode(row.cursor().orderTime(), row.cursor().id()));
    }

    @Override
    public CursorPage<DocumentLibrary.FolderRow> listFolders(SessionContext session, UUID department, UUID parent,
                                                               String cursor, int limit) {
        PageCursor.limit(limit);
        UUID after = PageCursor.id(cursor);
        if (department == null || !authorization.hasRole(session, "READ", null) || !readableFolder(session, parent)) {
            return CursorPage.empty();
        }
        var manage = authorization.hasRole(session, "DOCUMENT_MANAGE", department)
                ? authorization.actionFilter(session, "DOCUMENT_MANAGE") : null;
        var rows = dao.folders(session.organizationId(), department, parent, after, limit + 1,
                authorization.readFilter(session), manage);
        return CursorPage.of(rows, limit, row -> new DocumentLibrary.FolderRow(row.folder(), row.rowVersion(), row.manage()),
                row -> row.folder().id().toString());
    }

    @Override
    public DocumentLibrary.Capabilities capabilities(SessionContext session) {
        var department = dao.department(session).orElse(null);
        return new DocumentLibrary.Capabilities(department != null && authorization.hasRole(session, "DOCUMENT_UPLOAD", department),
                department != null && authorization.hasRole(session, "DOCUMENT_MANAGE", department));
    }

    private boolean readableFolder(SessionContext session, UUID id) {
        if (id == null) {
            return true;
        }
        var result = authorization.checkRead(session, id, "FOLDER");
        return result.allowed() && !result.emergency();
    }



    private DocumentLibraryCursor decodeDocumentCursor(String cursor) {
        var value = PageCursor.decode(cursor, 2);
        if (value == null) return null;
        try {
            return new DocumentLibraryCursor(UUID.fromString(value[1]), OffsetDateTime.parse(value[0]));
        } catch (IllegalArgumentException | java.time.DateTimeException exception) {
            throw PageCursor.invalid();
        }
    }


    @Override
    public boolean ownsDocument(SessionContext session, UUID document) {
        return dao.ownsDocument(session, document);
    }

    @Override
    public java.util.Optional<java.time.OffsetDateTime> emergencyUntil(SessionContext session, UUID document) {
        return dao.emergencyUntil(session, document);
    }
}
