// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.job.controller;

import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.job.service.JobOperationsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class JobOperationsController {
    private final JobOperationsService service;

    JobOperationsController(JobOperationsService service) {
        this.service = service;
    }

    @GetMapping("/operations/capabilities")
    public Map<String, Boolean> capabilities(HttpServletRequest request, Authentication auth) {
        return Map.of("operations", service.available(RequestActor.from(request, auth)));
    }

    @GetMapping("/operations")
    public JobOperationsDashboardResponse dashboard(HttpServletRequest request, Authentication auth) {
        return JobConverter.response(service.dashboard(RequestActor.from(request, auth)));
    }

    @GetMapping("/jobs/{id}")
    public JobOperationsJobResponse job(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return JobConverter.response(service.find(RequestActor.from(request, auth), id));
    }

    @PostMapping("/jobs/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, UUID> retry(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                   @RequestBody JobOperationsRetryRequest bodyRequest) {
        var body = JobConverter.model(bodyRequest);
        var result = service.retry(RequestActor.from(request, auth), id, key, body);
        return Map.of("job_id", result.jobId());
    }
}
