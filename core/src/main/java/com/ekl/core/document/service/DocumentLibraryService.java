// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.core.document.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.core.document.LibraryPage;

public interface DocumentLibraryService {
    LibraryPage<DocumentLibrary.DocumentRow> listDocuments(RequestActor actor, DocumentLibrary.View view,
                                                           UUID folder, String cursor, int limit);
    LibraryPage<DocumentLibrary.FolderRow> listFolders(RequestActor actor, UUID department, UUID parent,
                                                       String cursor, int limit);
    DocumentLibrary.Capabilities capabilities(RequestActor actor);
}
