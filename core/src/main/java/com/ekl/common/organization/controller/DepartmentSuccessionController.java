// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.organization.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.organization.DepartmentSuccession;
import com.ekl.common.organization.service.DepartmentSuccessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/org-change-events")
@PreAuthorize("isAuthenticated()")
class DepartmentSuccessionController {
    private final DepartmentSuccessionService service;

    DepartmentSuccessionController(DepartmentSuccessionService service) {
        this.service = service;
    }

    @GetMapping
    public DepartmentSuccession.Dashboard list(HttpServletRequest request, Authentication auth) {
        return service.list(RequestActor.from(request, auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> create(HttpServletRequest request, Authentication auth,
                                    @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                    @RequestBody DepartmentSuccession.Create body) {
        var result = service.create(RequestActor.from(request, auth), key, body);
        return Map.of("event_id", result.id());
    }

    @PostMapping("/{id}/{command:preview|apply|cancel}")
    public DepartmentSuccession.Event change(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                             @PathVariable("command") String command, @RequestBody DepartmentSuccession.Change body) {
        var actor = RequestActor.from(request, auth);
        return switch (command) {
            case "preview" -> service.preview(actor, id, body);
            case "apply" -> service.apply(actor, id, body);
            case "cancel" -> service.cancel(actor, id, body);
            default -> throw new IllegalArgumentException("Unsupported succession command");
        };
    }

    @PostMapping("/{id}/approvals")
    @ResponseStatus(HttpStatus.CREATED)
    public DepartmentSuccession.Event approve(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                              @RequestBody DepartmentSuccession.Approval body) {
        return service.approve(RequestActor.from(request, auth), id, body);
    }

    @GetMapping("/{id}/manual-items")
    public List<DepartmentSuccession.Item> items(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return service.items(RequestActor.from(request, auth), id);
    }
}
