// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.common.organization.controller;

import com.ekl.framework.web.Convert;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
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
    public DepartmentSuccessionDashboardResponse list(HttpServletRequest request, Authentication auth) {
        return OrganizationConverter.response(service.list(RequestActor.from(request, auth)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> create(HttpServletRequest request, Authentication auth,
                                    @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                    @RequestBody DepartmentSuccessionCreateRequest bodyRequest) {
        var body = OrganizationConverter.model(bodyRequest);
        var result = service.create(RequestActor.from(request, auth), key, body);
        return Map.of("event_id", result.id());
    }

    @PostMapping("/{id}/{command:preview|apply|cancel}")
    public DepartmentSuccessionEventResponse change(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                             @PathVariable("command") String command, @RequestBody DepartmentSuccessionChangeRequest bodyRequest) {
        var body = OrganizationConverter.model(bodyRequest);
        var actor = RequestActor.from(request, auth);
        return OrganizationConverter.response(switch (command) {
            case "preview" -> service.preview(actor, id, body);
            case "apply" -> service.apply(actor, id, body);
            case "cancel" -> service.cancel(actor, id, body);
            default -> throw new IllegalArgumentException("Unsupported succession command");
        });
    }

    @PostMapping("/{id}/approvals")
    @ResponseStatus(HttpStatus.CREATED)
    public DepartmentSuccessionEventResponse approve(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                              @RequestBody DepartmentSuccessionApprovalRequest bodyRequest) {
        var body = OrganizationConverter.model(bodyRequest);
        return OrganizationConverter.response(service.approve(RequestActor.from(request, auth), id, body));
    }

    @GetMapping("/{id}/manual-items")
    public List<DepartmentSuccessionItemResponse> items(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return Convert.list(service.items(RequestActor.from(request, auth), id), OrganizationConverter::response);
    }
}
