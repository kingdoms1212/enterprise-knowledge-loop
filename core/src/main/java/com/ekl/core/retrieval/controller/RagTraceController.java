// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval.controller;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.RagTrace;
import com.ekl.core.retrieval.service.RagTraceService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class RagTraceController {
    private final RagTraceService service;

    RagTraceController(RagTraceService service) {
        this.service = service;
    }

    @GetMapping("/rag-requests")
    public List<RagTrace.Summary> recent(HttpServletRequest request, Authentication auth,
                                         @RequestParam(value = "status", required = false) String status,
                                         @RequestParam(value = "limit", required = false) Integer limit) {
        return service.recent(RequestActor.from(request, auth), status, limit);
    }

    @GetMapping("/rag-requests/{id}")
    public RagTrace.Detail detail(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return service.detail(RequestActor.from(request, auth), id);
    }
}
