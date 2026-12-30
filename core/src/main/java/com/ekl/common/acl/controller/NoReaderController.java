// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.controller;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.acl.service.NoReaderService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/no-reader-items")
@PreAuthorize("isAuthenticated()")
class NoReaderController {
    private final NoReaderService service;

    NoReaderController(NoReaderService service) {
        this.service = service;
    }

    @GetMapping
    public List<NoReader.Item> list(HttpServletRequest request, Authentication auth) {
        return service.list(RequestActor.from(request, auth));
    }

    @PostMapping("/{id}/resolve")
    public CommandResult resolve(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                 @RequestBody NoReader.Resolve body) {
        return service.resolve(RequestActor.from(request, auth), id, body);
    }
}
