// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 API
package com.ekl.core.assistant.controller;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.assistant.Assistant;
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
    private final AssistantService assistant;

    AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    @PostMapping("/issues/{id}/assistant-runs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Assistant.Run run(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return assistant.run(RequestActor.from(request, auth), id);
    }

    @GetMapping("/issues/{id}/assistant-runs")
    @PreAuthorize("isAuthenticated()")
    public Assistant.Runs runs(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return assistant.runs(RequestActor.from(request, auth), id);
    }

    @PostMapping("/assistant-proposals/{id}/approve")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Assistant.Decided> approve(HttpServletRequest request, Authentication auth,
                                                     @PathVariable("id") UUID id,
                                                     @RequestBody(required = false) Assistant.Approve input) {
        var decided = assistant.approve(RequestActor.from(request, auth), id, input);
        return ResponseEntity.status("STALE".equals(decided.state()) ? HttpStatus.CONFLICT : HttpStatus.OK).body(decided);
    }

    @PostMapping("/assistant-proposals/{id}/reject")
    @PreAuthorize("isAuthenticated()")
    public Assistant.Decided reject(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @RequestBody Assistant.Reject input) {
        return assistant.reject(RequestActor.from(request, auth), id, input);
    }
}
