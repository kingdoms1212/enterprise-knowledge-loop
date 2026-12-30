// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S090] 2026-12-30 목록을 권한 조건 붙인 SQL 한 번으로(후보마다 판정·조회하던 N+1 없앰), Service 대신 공통 BLO
package com.ekl.core.document.blo;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.core.document.LibraryPage;
import com.ekl.core.document.dao.DocumentLibraryDao;
import com.ekl.core.document.DocumentLibraryCursor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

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
    public LibraryPage<DocumentLibrary.DocumentRow> listDocuments(SessionContext session, DocumentLibrary.View view,
                                                                   UUID folder, String cursor, int limit) {
        validateLimit(limit);
        var after = decodeDocumentCursor(cursor);
        var department = dao.department(session).orElse(null);
        if (department == null || !authorization.hasRole(session, "READ", department) || !readableFolder(session, folder)) {
            return new LibraryPage<>(List.of(), null);
        }
        // One row more than the page tells whether a next page exists.
        var rows = dao.documents(session, department, view, folder, after, limit + 1, authorization.readFilter(session));
        var page = rows.subList(0, Math.min(limit, rows.size()));
        var items = page.stream().map(row -> new DocumentLibrary.DocumentRow(row.document(), row.classificationLevel(),
                row.policyOrigin(), row.updatedAt())).toList();
        return new LibraryPage<>(items, rows.size() > limit ? encodeDocumentCursor(page.getLast().cursor()) : null);
    }

    @Override
    public LibraryPage<DocumentLibrary.FolderRow> listFolders(SessionContext session, UUID department, UUID parent,
                                                               String cursor, int limit) {
        validateLimit(limit);
        UUID after = cursor == null ? null : parseUuid(cursor);
        if (department == null || !authorization.hasRole(session, "READ", null) || !readableFolder(session, parent)) {
            return new LibraryPage<>(List.of(), null);
        }
        var manage = authorization.hasRole(session, "DOCUMENT_MANAGE", department)
                ? authorization.actionFilter(session, "DOCUMENT_MANAGE") : null;
        var rows = dao.folders(session.organizationId(), department, parent, after, limit + 1,
                authorization.readFilter(session), manage);
        var items = rows.subList(0, Math.min(limit, rows.size())).stream()
                .map(row -> new DocumentLibrary.FolderRow(row.folder(), row.rowVersion(), row.manage())).toList();
        return new LibraryPage<>(items, rows.size() > limit ? items.getLast().folder().id().toString() : null);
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

    private void validateLimit(int limit) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
    }

    private String encodeDocumentCursor(DocumentLibraryCursor cursor) {
        var value = cursor.orderTime() + "|" + cursor.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private DocumentLibraryCursor decodeDocumentCursor(String cursor) {
        if (cursor == null) {
            return null;
        }
        try {
            if (cursor.length() > 128) {
                throw new IllegalArgumentException();
            }
            var value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", -1);
            if (value.length != 2) {
                throw new IllegalArgumentException();
            }
            return new DocumentLibraryCursor(UUID.fromString(value[1]), OffsetDateTime.parse(value[0]));
        } catch (IllegalArgumentException | java.time.DateTimeException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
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
