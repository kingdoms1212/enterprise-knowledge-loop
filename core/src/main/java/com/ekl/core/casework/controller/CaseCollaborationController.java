package com.ekl.core.casework.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.casework.CaseCollaboration;
import com.ekl.core.casework.service.CaseCollaborationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class CaseCollaborationController {
    private final CaseCollaborationService collaboration;

    CaseCollaborationController(CaseCollaborationService collaboration) {
        this.collaboration = collaboration;
    }

    @GetMapping("/cases/{id}/department-tasks")
    public CaseCollaboration.Tasks forCase(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return collaboration.forCase(RequestActor.from(request, auth), id);
    }

    @GetMapping("/department-tasks")
    public List<CaseCollaboration.Task> received(HttpServletRequest request, Authentication auth) {
        return collaboration.received(RequestActor.from(request, auth));
    }

    @PostMapping("/cases/{id}/department-tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> request(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                       @RequestBody CaseCollaboration.Request input) {
        var result = collaboration.request(RequestActor.from(request, auth), id, key, input);
        return Map.of("task_id", result.id(), "row_version", result.rowVersion());
    }

    @PostMapping("/department-tasks/{id}/{command:accept|start|complete|return|cancel|request}")
    public Map<String, Object> transition(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                          @PathVariable("command") String command,
                                          @RequestBody CaseCollaboration.Transition input) {
        var result = collaboration.transition(RequestActor.from(request, auth), id, command, input);
        return Map.of("task_id", result.id(), "row_version", result.rowVersion());
    }

    @GetMapping("/department-tasks/{id}/records")
    public CaseCollaboration.Records records(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return collaboration.records(RequestActor.from(request, auth), id);
    }

    @PostMapping("/department-tasks/{id}/opinions")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> opinion(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody CaseCollaboration.Opinion input) {
        return Map.of("id", collaboration.opinion(RequestActor.from(request, auth), id, input));
    }

    @PostMapping("/department-tasks/{id}/actions")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> action(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody CaseCollaboration.Action input) {
        return Map.of("id", collaboration.action(RequestActor.from(request, auth), id, input));
    }

    @PostMapping("/department-tasks/{id}/references")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> reference(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody CaseCollaboration.Reference input) {
        return Map.of("id", collaboration.reference(RequestActor.from(request, auth), id, input));
    }
}
