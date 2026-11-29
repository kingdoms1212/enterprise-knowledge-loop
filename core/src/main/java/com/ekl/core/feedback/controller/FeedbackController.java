package com.ekl.core.feedback.controller;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.feedback.Feedback;
import com.ekl.core.feedback.service.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FeedbackController {
    private final FeedbackService service;

    FeedbackController(FeedbackService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/feedback")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Feedback.Result> submit(HttpServletRequest request, Authentication auth,
                                                  @RequestBody Feedback.Submit input) {
        var result = service.submit(RequestActor.from(request, auth), input);
        return ResponseEntity.status(result.recorded() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
    }
}
