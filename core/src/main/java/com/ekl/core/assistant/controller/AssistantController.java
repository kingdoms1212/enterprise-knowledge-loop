// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 API
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
// [S108] 2027-01-01 실행은 트랜잭션 없는 흐름(AssistantFlow)으로 받음
package com.ekl.core.assistant.controller;

import com.ekl.framework.web.Convert;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.assistant.flow.AssistantFlow;
import com.ekl.core.assistant.service.AssistantService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Runs, steps and proposals of the VOC assistant. Who may do what is decided by the existing issue rules. */
@RestController
@RequestMapping("/api/v1")
class AssistantController {
    private final AssistantFlow runner;
    private final AssistantService assistant;

    AssistantController(AssistantFlow runner, AssistantService assistant) {
        this.runner = runner;
        this.assistant = assistant;
    }

    @PostMapping("/issues/{id}/assistant-runs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public AssistantRunResponse run(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return AssistantConverter.response(runner.run(RequestActor.from(request, auth), id));
    }

    @GetMapping("/issues/{id}/assistant-runs")
    @PreAuthorize("isAuthenticated()")
    public AssistantRunsResponse runs(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return AssistantConverter.response(assistant.runs(RequestActor.from(request, auth), id));
    }

    @PostMapping("/assistant-proposals/{id}/approve")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<AssistantDecidedResponse> approve(HttpServletRequest request, Authentication auth,
                                                     @PathVariable("id") UUID id,
                                                     @RequestBody(required = false) AssistantApproveRequest inputRequest) {
        var input = AssistantConverter.model(inputRequest);
        var decided = assistant.approve(RequestActor.from(request, auth), id, input);
        return Convert.entity(ResponseEntity.status("STALE".equals(decided.state()) ? HttpStatus.CONFLICT : HttpStatus.OK).body(decided), AssistantConverter::response);
    }

    @PostMapping("/assistant-proposals/{id}/reject")
    @PreAuthorize("isAuthenticated()")
    public AssistantDecidedResponse reject(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @RequestBody AssistantRejectRequest inputRequest) {
        var input = AssistantConverter.model(inputRequest);
        return AssistantConverter.response(assistant.reject(RequestActor.from(request, auth), id, input));
    }
}
