package com.ekl.core.issue.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.service.IssueCommandService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/issues")
class IssueCommandController {
    private final IssueCommandService cases;

    IssueCommandController(IssueCommandService cases) {
        this.cases = cases;
    }

    @GetMapping("/{id}/handler")
    @PreAuthorize("isAuthenticated()")
    public IssueChange.HandlerOptions handlers(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return cases.handlerOptions(RequestActor.from(request, auth), id);
    }

    @PostMapping("/{id}/handler")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> changeHandler(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                             @RequestBody IssueChange.Handler input) {
        var result = cases.changeHandler(RequestActor.from(request, auth), id, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }

    @PutMapping("/{id}/knowledge-setting")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> setKnowledge(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                            @RequestBody IssueChange.KnowledgeSetting input) {
        var result = cases.setKnowledge(RequestActor.from(request, auth), id, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }

    @PostMapping("/{id}/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> decide(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @RequestBody IssueChange.Decide input) {
        var result = cases.decide(RequestActor.from(request, auth), id, input);
        return Map.of("decision_id", result.id(), "row_version", result.rowVersion());
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> close(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody IssueChange.Close input) {
        var result = cases.close(RequestActor.from(request, auth), id, key, input);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("issue_id", result.id());
        response.put("row_version", result.rowVersion());
        if (result.jobId() != null) {
            response.put("job_id", result.jobId());
        }
        return response;
    }

    @PostMapping("/{id}/links")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> link(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @RequestBody IssueChange.Link input) {
        return Map.of("link_id", cases.addLink(RequestActor.from(request, auth), id, input).id());
    }

    @PostMapping("/{id}/links/{link}/remove")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> unlink(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @PathVariable("link") UUID link, @RequestBody IssueChange.LinkRemoval input) {
        return Map.of("link_id", cases.removeLink(RequestActor.from(request, auth), id, link, input).id());
    }

    @PostMapping("/{id}/duplicate")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> duplicate(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                         @RequestBody IssueChange.Duplicate input) {
        var result = cases.closeDuplicate(RequestActor.from(request, auth), id, key, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }
}
