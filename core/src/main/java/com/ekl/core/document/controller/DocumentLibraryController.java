// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.document.controller;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.framework.page.CursorPage;
import com.ekl.core.document.service.DocumentLibraryService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class DocumentLibraryController {
    private final DocumentLibraryService library;

    DocumentLibraryController(DocumentLibraryService library) {
        this.library = library;
    }

    @GetMapping("/documents")
    @PreAuthorize("isAuthenticated()")
    public CursorPage<DocumentLibraryDocumentRowResponse> documents(HttpServletRequest request, Authentication auth,
            @RequestParam(name = "view", defaultValue = "MY_DEPARTMENT") DocumentLibrary.View view,
            @RequestParam(name = "folder_id", required = false) UUID folder,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return library.listDocuments(RequestActor.from(request, auth), view, folder, cursor, limit).map(DocumentConverter::response);
    }

    @GetMapping("/document-folders")
    @PreAuthorize("isAuthenticated()")
    public CursorPage<DocumentLibraryFolderRowResponse> folders(HttpServletRequest request, Authentication auth,
            @RequestParam(name = "owner_department_id") UUID department,
            @RequestParam(name = "parent_id", required = false) UUID parent,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return library.listFolders(RequestActor.from(request, auth), department, parent, cursor, limit).map(DocumentConverter::response);
    }

    @GetMapping("/document-library/capabilities")
    @PreAuthorize("isAuthenticated()")
    public DocumentLibraryCapabilitiesResponse capabilities(HttpServletRequest request, Authentication auth) {
        return DocumentConverter.response(library.capabilities(RequestActor.from(request, auth)));
    }
}
