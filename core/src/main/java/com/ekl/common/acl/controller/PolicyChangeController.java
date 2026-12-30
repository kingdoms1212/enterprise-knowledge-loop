// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.acl.controller;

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
    public PolicyChange.View rules(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                   @PathVariable("id") UUID id) {
        return service.view(RequestActor.from(request, auth), kind, id);
    }

    @PostMapping(RESOURCE + "/policy-rules/preview")
    public PolicyChange.Preview preview(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                        @PathVariable("id") UUID id, @RequestBody PolicyChange.Edit body) {
        return service.preview(RequestActor.from(request, auth), kind, id, body);
    }

    @PostMapping(RESOURCE + "/policy-rules/changes")
    public ResponseEntity<PolicyChange.Result> apply(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                                    @PathVariable("id") UUID id, @RequestBody PolicyChange.Apply body) {
        return reply(service.apply(RequestActor.from(request, auth), kind, id, body));
    }

    @PostMapping(RESOURCE + "/move")
    public ResponseEntity<PolicyChange.Result> move(HttpServletRequest request, Authentication auth, @PathVariable("kind") String kind,
                                                   @PathVariable("id") UUID id, @RequestBody PolicyChange.Move body) {
        return reply(service.move(RequestActor.from(request, auth), kind, id, body));
    }

    @GetMapping("/policy-change-requests")
    public List<PolicyChange.Pending> pending(HttpServletRequest request, Authentication auth) {
        return service.pending(RequestActor.from(request, auth));
    }

    @PostMapping("/policy-change-requests/{id}/decision")
    public PolicyChange.Pending decide(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody PolicyChange.Decision body) {
        return service.decide(RequestActor.from(request, auth), id, body);
    }

    private ResponseEntity<PolicyChange.Result> reply(PolicyChange.Result result) {
        return result.requestId() == null ? ResponseEntity.ok(result) : ResponseEntity.accepted().body(result);
    }
}
