// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.issue.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.issue.service.IssueCommandService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/issues")
class IssueCommandController {
    private final IssueCommandService cases;

    IssueCommandController(IssueCommandService cases) {
        this.cases = cases;
    }

    @GetMapping("/{id}/handler")
    @PreAuthorize("isAuthenticated()")
    public IssueChangeHandlerOptionsResponse handlers(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return IssueConverter.response(cases.handlerOptions(RequestActor.from(request, auth), id));
    }

    @PostMapping("/{id}/handler")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> changeHandler(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                             @RequestBody IssueChangeHandlerRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = cases.changeHandler(RequestActor.from(request, auth), id, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }

    @PutMapping("/{id}/knowledge-setting")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> setKnowledge(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                            @RequestBody IssueChangeKnowledgeSettingRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = cases.setKnowledge(RequestActor.from(request, auth), id, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }

    @PostMapping("/{id}/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> decide(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @RequestBody IssueChangeDecideRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = cases.decide(RequestActor.from(request, auth), id, input);
        return Map.of("decision_id", result.id(), "row_version", result.rowVersion());
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> close(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody IssueChangeCloseRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = cases.close(RequestActor.from(request, auth), id, key, input);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("issue_id", result.id());
        response.put("row_version", result.rowVersion());
        if (result.jobId() != null) {
            response.put("job_id", result.jobId());
        }
        return response;
    }

    @PostMapping("/{id}/links")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> link(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @RequestBody IssueChangeLinkRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        return Map.of("link_id", cases.addLink(RequestActor.from(request, auth), id, input).id());
    }

    @PostMapping("/{id}/links/{link}/remove")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> unlink(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @PathVariable("link") UUID link, @RequestBody IssueChangeLinkRemovalRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        return Map.of("link_id", cases.removeLink(RequestActor.from(request, auth), id, link, input).id());
    }

    @PostMapping("/{id}/duplicate")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> duplicate(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                         @RequestBody IssueChangeDuplicateRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = cases.closeDuplicate(RequestActor.from(request, auth), id, key, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }
}
