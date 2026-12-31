// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.issue.controller;

import com.ekl.framework.web.Convert;
import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.page.CursorPage;
import com.ekl.core.issue.service.IssueWorkspaceService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/issues")
class IssueWorkspaceController {
    private final IssueWorkspaceService workspace;

    IssueWorkspaceController(IssueWorkspaceService workspace) {
        this.workspace = workspace;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public CursorPage<IssueWorkspaceRowResponse> list(HttpServletRequest request, Authentication auth,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return workspace.list(RequestActor.from(request, auth), cursor, limit).map(IssueConverter::response);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<IssueWorkspaceDetailResponse> detail(HttpServletRequest request, Authentication auth,
                                                        @PathVariable("id") UUID id) {
        return Convert.entity(ResponseEntity.of(workspace.find(RequestActor.from(request, auth), id)), IssueConverter::response);
    }

    @GetMapping("/{id}/raw")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<IssueWorkspaceRawResponse> raw(HttpServletRequest request, Authentication auth,
                                                  @PathVariable("id") UUID id) {
        return Convert.entity(workspace.raw(RequestActor.from(request, auth), id)
                .map(payload -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(payload))
                .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build()), IssueConverter::response);
    }

    @GetMapping("/{id}/similar")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<IssueWorkspaceSimilarResponse>> similar(HttpServletRequest request, Authentication auth,
                                                                @PathVariable("id") UUID id) {
        return Convert.entity(ResponseEntity.of(workspace.similar(RequestActor.from(request, auth), id)), x0 -> Convert.list(x0, IssueConverter::response));
    }

    @GetMapping("/capabilities")
    @PreAuthorize("isAuthenticated()")
    public IssueWorkspaceCapabilitiesResponse capabilities(HttpServletRequest request, Authentication auth) {
        return IssueConverter.response(workspace.capabilities(RequestActor.from(request, auth)));
    }
}
