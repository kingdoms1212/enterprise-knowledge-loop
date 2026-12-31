// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.distribution.controller;

import com.ekl.framework.web.Convert;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.distribution.service.DistributionCommandService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/distributions")
class DistributionCommandController {
    private final DistributionCommandService distributions;

    DistributionCommandController(DistributionCommandService distributions) {
        this.distributions = distributions;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> create(HttpServletRequest request, Authentication auth,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody DistributionPlanRequest inputRequest) {
        var input = DistributionConverter.model(inputRequest);
        var result = distributions.create(RequestActor.from(request, auth), key, input);
        return Map.of("distribution_id", result.id(), "job_id", result.jobId(), "row_version", result.rowVersion());
    }

    @org.springframework.web.bind.annotation.GetMapping("/departments")
    @PreAuthorize("isAuthenticated()")
    public java.util.List<TargetDepartmentNodeResponse> departments(
            HttpServletRequest request, Authentication auth) {
        return Convert.list(distributions.departments(RequestActor.from(request, auth)), DistributionConverter::response);
    }

    @PostMapping("/preview")
    @PreAuthorize("isAuthenticated()")
    public DistributionPreviewResultResponse preview(HttpServletRequest request, Authentication auth,
                                              @RequestBody DistributionPreviewRequest inputRequest) {
        var input = DistributionConverter.model(inputRequest);
        return DistributionConverter.response(distributions.preview(RequestActor.from(request, auth), input));
    }

    @PostMapping("/{id}/acknowledgements")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> acknowledge(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        var timestamp = distributions.acknowledge(RequestActor.from(request, auth), id);
        return Map.of("distribution_id", id, "acknowledged_at", timestamp);
    }

    @PostMapping("/{id}/redeliver")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> redeliver(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = distributions.redeliver(RequestActor.from(request, auth), id, key);
        return Map.of("distribution_id", result.id(), "job_id", result.jobId(), "row_version", result.rowVersion());
    }
}
