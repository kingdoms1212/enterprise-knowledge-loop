// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.document.controller;

import com.ekl.framework.web.Convert;
import java.util.UUID;

import com.ekl.core.document.service.DocumentAccessService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/documents")
class DocumentController {
    private final DocumentAccessService documents;

    DocumentController(DocumentAccessService documents) {
        this.documents = documents;
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<DocumentDetailResponse> detail(@PathVariable("id") UUID id, HttpServletRequest request,
                                                 Authentication authentication) {
        var session = request.getSession(false);
        if (session == null) {
            return ResponseEntity.status(401).build();
        }
        return Convert.entity(ResponseEntity.of(documents.findDocument(session.getId(),
                UUID.fromString(authentication.getName()), id)), DocumentConverter::response);
    }
}
