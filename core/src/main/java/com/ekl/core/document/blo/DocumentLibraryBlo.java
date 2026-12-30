// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.core.document.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.core.document.LibraryPage;

public interface DocumentLibraryBlo {
    LibraryPage<DocumentLibrary.DocumentRow> listDocuments(SessionContext session, DocumentLibrary.View view,
                                                           UUID folder, String cursor, int limit);
    LibraryPage<DocumentLibrary.FolderRow> listFolders(SessionContext session, UUID department, UUID parent,
                                                       String cursor, int limit);
    DocumentLibrary.Capabilities capabilities(SessionContext session);

    /** The signed-in user uploaded the document (may withdraw it even without the manage role). */
    boolean ownsDocument(SessionContext session, UUID document);

    /** End of the user's active emergency access to the document, if any. */
    java.util.Optional<java.time.OffsetDateTime> emergencyUntil(SessionContext session, UUID document);
}
