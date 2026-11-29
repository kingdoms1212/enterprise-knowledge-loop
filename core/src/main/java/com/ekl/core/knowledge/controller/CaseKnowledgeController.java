package com.ekl.core.knowledge.controller;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.CaseKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.service.CaseKnowledgeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@PreAuthorize("isAuthenticated()")
class CaseKnowledgeController {
    private final CaseKnowledgeService service;
    CaseKnowledgeController(CaseKnowledgeService service) { this.service = service; }

    @PostMapping("/api/v1/cases/{id}/knowledge-drafts")
    @ResponseStatus(HttpStatus.CREATED)
    public NewKnowledge.Created create(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody CaseKnowledge input) {
        return service.create(RequestActor.from(request, auth), id, key, input);
    }
}
