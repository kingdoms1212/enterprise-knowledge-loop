// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.common.acl.controller;

import com.ekl.framework.web.Convert;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.common.acl.service.PolicyChangeService;
import com.ekl.framework.session.RequestActor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class PolicyChangeController {
    private static final String RESOURCE = "/{kind:documents|document-folders}/{id}";
    private final PolicyChangeService service;

    PolicyChangeController(PolicyChangeService service) {
        this.service = service;
    }

    @GetMapping(RESOURCE + "/policy-rules")
    public PolicyChangeViewResponse rules(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                   @PathVariable("id") UUID id) {
        return AclConverter.response(service.view(RequestActor.from(request, auth), kind, id));
    }

    @PostMapping(RESOURCE + "/policy-rules/preview")
    public PolicyChangePreviewResponse preview(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                        @PathVariable("id") UUID id, @RequestBody PolicyChangeEditRequest bodyRequest) {
        var body = AclConverter.model(bodyRequest);
        return AclConverter.response(service.preview(RequestActor.from(request, auth), kind, id, body));
    }

    @PostMapping(RESOURCE + "/policy-rules/changes")
    public ResponseEntity<PolicyChangeResultResponse> apply(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                                    @PathVariable("id") UUID id, @RequestBody PolicyChangeApplyRequest bodyRequest) {
        var body = AclConverter.model(bodyRequest);
        return Convert.entity(reply(service.apply(RequestActor.from(request, auth), kind, id, body)), AclConverter::response);
    }

    @PostMapping(RESOURCE + "/move")
    public ResponseEntity<PolicyChangeResultResponse> move(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                                   @PathVariable("id") UUID id, @RequestBody PolicyChangeMoveRequest bodyRequest) {
        var body = AclConverter.model(bodyRequest);
        return Convert.entity(reply(service.move(RequestActor.from(request, auth), kind, id, body)), AclConverter::response);
    }

    @GetMapping("/policy-change-requests")
    public List<PolicyChangePendingResponse> pending(HttpServletRequest request, Authentication auth) {
        return Convert.list(service.pending(RequestActor.from(request, auth)), AclConverter::response);
    }

    @PostMapping("/policy-change-requests/{id}/decision")
    public PolicyChangePendingResponse decide(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody PolicyChangeDecisionRequest bodyRequest) {
        var body = AclConverter.model(bodyRequest);
        return AclConverter.response(service.decide(RequestActor.from(request, auth), id, body));
    }

    private ResponseEntity<PolicyChange.Result> reply(PolicyChange.Result result) {
        return result.requestId() == null ? ResponseEntity.ok(result) : ResponseEntity.accepted().body(result);
    }
}
