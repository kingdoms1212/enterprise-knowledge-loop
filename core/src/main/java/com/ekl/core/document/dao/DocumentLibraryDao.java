// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 목록을 권한 조건 붙인 SQL 한 번으로(후보마다 판정·조회하던 N+1 없앰)
package com.ekl.core.document.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.folder.FolderSummary;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.TableDao;
import com.ekl.framework.session.SessionContext;

public interface DocumentLibraryDao extends TableDao<DocumentRow> {
    Optional<UUID> department(SessionContext session);
    boolean ownsDocument(SessionContext session, UUID document);

    java.util.Optional<java.time.OffsetDateTime> emergencyUntil(SessionContext session, UUID document);

    /** One page of documents the READ filter allows, newest first, with their summary and policy columns. */
    List<DocumentEntry> documents(SessionContext session, UUID department, DocumentLibrary.View view,
                                  UUID folder, Cursor after, int limit, ReadAccess read);

    /**
     * One page of folders the READ filter allows, by id. {@code manage} is the DOCUMENT_MANAGE filter, or null when
     * the user does not manage the department (every row is then not manageable).
     */
    List<FolderEntry> folders(UUID organization, UUID department, UUID parent, UUID after, int limit,
                              ReadAccess read, ReadAccess manage);

    record Cursor(UUID id, OffsetDateTime orderTime) {
    }

    record DocumentEntry(DocumentSummary document, int classificationLevel, String policyOrigin,
                         OffsetDateTime updatedAt, Cursor cursor) {
    }

    record FolderEntry(FolderSummary folder, long rowVersion, boolean manage) {
    }
}
