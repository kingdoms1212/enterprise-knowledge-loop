// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.knowledge.controller;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.page.CursorPage;
import com.ekl.core.knowledge.service.KnowledgeWorkspaceService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge")
@PreAuthorize("isAuthenticated()")
class KnowledgeWorkspaceController {
    private final KnowledgeWorkspaceService workspace;

    KnowledgeWorkspaceController(KnowledgeWorkspaceService workspace) {
        this.workspace = workspace;
    }

    @GetMapping("/drafts")
    CursorPage<KnowledgeWorkspaceRowResponse> drafts(HttpServletRequest request, Authentication authentication,
                                             @RequestParam(required = false) String cursor,
                                             @RequestParam(defaultValue = "20") int limit) {
        return workspace.drafts(RequestActor.from(request, authentication), cursor, limit).map(KnowledgeConverter::response);
    }

    @GetMapping("/versions/{version}")
    KnowledgeWorkspaceDetailResponse detail(HttpServletRequest request, Authentication authentication,
                                     @PathVariable UUID version) {
        return KnowledgeConverter.response(workspace.detail(RequestActor.from(request, authentication), version));
    }

    @GetMapping("/reviews")
    CursorPage<KnowledgeWorkspaceRowResponse> reviews(HttpServletRequest request, Authentication authentication,
                                              @RequestParam(required = false) String cursor,
                                              @RequestParam(defaultValue = "20") int limit) {
        return workspace.reviews(RequestActor.from(request, authentication), cursor, limit).map(KnowledgeConverter::response);
    }
}
