package com.ekl.common.acl.controller;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.EmergencyAccess;
import com.ekl.common.acl.service.EmergencyAccessService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/emergency-access-requests")
@PreAuthorize("isAuthenticated()")
class EmergencyAccessController {
    private final EmergencyAccessService service;

    EmergencyAccessController(EmergencyAccessService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CommandResult request(HttpServletRequest request, Authentication auth, @RequestBody EmergencyAccess.Request body) {
        return service.request(RequestActor.from(request, auth), body);
    }

    @GetMapping
    public List<EmergencyAccess.Item> list(HttpServletRequest request, Authentication auth,
                                           @RequestParam(name = "state", required = false) String state) {
        return service.list(RequestActor.from(request, auth), state);
    }

    @PostMapping("/{id}/decision")
    public CommandResult decide(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                @RequestBody EmergencyAccess.Decision body) {
        return service.decide(RequestActor.from(request, auth), id, body);
    }

    @PostMapping("/{id}/revoke")
    public CommandResult revoke(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                @RequestBody EmergencyAccess.Close body) {
        return service.revoke(RequestActor.from(request, auth), id, body);
    }

    @PostMapping("/{id}/cancel")
    public CommandResult cancel(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                @RequestBody EmergencyAccess.Close body) {
        return service.cancel(RequestActor.from(request, auth), id, body);
    }
}
