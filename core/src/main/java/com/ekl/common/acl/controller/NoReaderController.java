package com.ekl.common.acl.controller;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.acl.service.NoReaderService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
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
