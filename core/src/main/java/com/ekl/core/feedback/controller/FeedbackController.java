// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.feedback.controller;

import com.ekl.framework.web.Convert;
import com.ekl.framework.session.RequestActor;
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
    public ResponseEntity<FeedbackResultResponse> submit(HttpServletRequest request, Authentication auth,
                                                  @RequestBody FeedbackSubmitRequest inputRequest) {
        var input = FeedbackConverter.model(inputRequest);
        var result = service.submit(RequestActor.from(request, auth), input);
        return Convert.entity(ResponseEntity.status(result.recorded() ? HttpStatus.CREATED : HttpStatus.OK).body(result), FeedbackConverter::response);
    }
}
