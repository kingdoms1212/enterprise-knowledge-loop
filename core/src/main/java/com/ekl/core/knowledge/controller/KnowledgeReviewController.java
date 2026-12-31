// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S018] 2026-11-29 지식 상신 회수
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.knowledge.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.knowledge.service.KnowledgeReviewService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class KnowledgeReviewController {
    private final KnowledgeReviewService review;

    KnowledgeReviewController(KnowledgeReviewService review) {
        this.review = review;
    }

    @PostMapping("/knowledge/{knowledge}/versions/{version}/submit")
    Map<String, UUID> submit(HttpServletRequest request, Authentication authentication,
                             @PathVariable UUID knowledge, @PathVariable UUID version,
                             @RequestBody KnowledgeReviewSubmitRequest inputRequest) {
        var input = KnowledgeConverter.model(inputRequest);
        return Map.of("step_id", review.submit(RequestActor.from(request, authentication), knowledge, version, input));
    }

    @org.springframework.web.bind.annotation.GetMapping("/knowledge/{knowledge}/versions/{version}/approval-line")
    KnowledgeReviewLinePreviewResponse linePreview(HttpServletRequest request, Authentication authentication,
                                            @PathVariable UUID knowledge, @PathVariable UUID version) {
        return KnowledgeConverter.response(review.linePreview(RequestActor.from(request, authentication), knowledge, version));
    }

    @PostMapping("/knowledge/{knowledge}/versions/{version}/withdraw")
    Map<String, Object> withdraw(HttpServletRequest request, Authentication authentication,
                                 @PathVariable UUID knowledge, @PathVariable UUID version,
                                 @RequestBody KnowledgeReviewSubmitRequest inputRequest) {
        var input = KnowledgeConverter.model(inputRequest);
        return Map.of("version_id", version,
                "row_version", review.withdraw(RequestActor.from(request, authentication), knowledge, version, input));
    }

    @PostMapping("/approval-steps/{step}/decision")
    ResponseEntity<Map<String, Object>> decide(HttpServletRequest request, Authentication authentication,
                                               @PathVariable UUID step,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                               @RequestBody KnowledgeReviewDecisionRequest inputRequest) {
        var input = KnowledgeConverter.model(inputRequest);
        var result = review.decide(RequestActor.from(request, authentication), step, key, input);
        var body = new LinkedHashMap<String, Object>();
        body.put("version_id", result.id());
        body.put("row_version", result.rowVersion());
        if (result.jobId() != null) {
            body.put("job_id", result.jobId());
        }
        return ResponseEntity.status(result.jobId() != null ? HttpStatus.ACCEPTED : HttpStatus.OK).body(body);
    }
}
