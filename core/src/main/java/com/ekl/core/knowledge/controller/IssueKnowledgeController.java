// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.knowledge.controller;

import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.core.knowledge.service.IssueKnowledgeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@PreAuthorize("isAuthenticated()")
class IssueKnowledgeController {
    private final IssueKnowledgeService service;
    IssueKnowledgeController(IssueKnowledgeService service) { this.service = service; }

    @PostMapping("/api/v1/issues/{id}/knowledge-drafts")
    @ResponseStatus(HttpStatus.CREATED)
    public NewKnowledgeCreatedResponse create(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody IssueKnowledgeRequest inputRequest) {
        var input = KnowledgeConverter.model(inputRequest);
        return KnowledgeConverter.response(service.create(RequestActor.from(request, auth), id, key, input));
    }
}
