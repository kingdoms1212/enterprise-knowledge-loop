// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리) 사람 확정
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.document.controller;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.document.DocumentCategory;
import com.ekl.core.document.service.DocumentCategoryService;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/documents")
class DocumentCategoryController {
    private final DocumentCategoryService categories;

    DocumentCategoryController(DocumentCategoryService categories) {
        this.categories = categories;
    }

    /** expected_category: the confirmed category the person saw (null when none), reason: why it differs from the AI. */
    record Input(String category, @JsonProperty("expected_category") String expectedCategory, String reason) {
    }

    @PostMapping("/{id}/category")
    @PreAuthorize("isAuthenticated()")
    public DocumentCategoryViewResponse decide(HttpServletRequest request, Authentication authentication,
                                        @PathVariable("id") UUID id, @RequestBody Input input) {
        return DocumentConverter.response(categories.decide(RequestActor.from(request, authentication), id,
                new DocumentCategory.Decision(input.category(), input.expectedCategory(), input.reason())));
    }
}
