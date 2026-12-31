// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유·감사 기록)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.retrieval.controller;

import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.service.PipelineManagementService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class PipelineManagementController {
    private final PipelineManagementService service;

    PipelineManagementController(PipelineManagementService service) {
        this.service = service;
    }

    @GetMapping("/pipelines")
    public PipelineManagementOverviewResponse overview(HttpServletRequest request, Authentication auth) {
        return RetrievalConverter.response(service.overview(RequestActor.from(request, auth)));
    }

    @PostMapping("/pipelines/{id}/{command:activate|rollback}")
    public Map<String, UUID> change(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @PathVariable("command") String command,
                                    @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                    @RequestBody PipelineManagementSwitchRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        var result = service.change(RequestActor.from(request, auth), id, key, "rollback".equals(command), body);
        return Map.of("activation_id", result.id());
    }

    // [S071] 2026-12-28 분류 프롬프트 활성화·롤백(평가 관문 R51)
    @PostMapping("/triage-prompts/{prompt}/{command:activate|rollback}")
    public Map<String, UUID> changeTriage(HttpServletRequest request, Authentication auth,
                                          @PathVariable("prompt") String prompt, @PathVariable("command") String command,
                                          @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                          @RequestBody PipelineManagementTriageSwitchRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        var result = service.changeTriage(RequestActor.from(request, auth), prompt, key, "rollback".equals(command), body);
        return Map.of("activation_id", result.id());
    }

    // [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유 필수)
    @PostMapping("/triage-rules/activate")
    public Map<String, UUID> useTriageRules(HttpServletRequest request, Authentication auth,
                                            @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                            @RequestBody PipelineManagementRulesSwitchRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        return Map.of("activation_id", service.useTriageRules(RequestActor.from(request, auth), key, body).id());
    }

    // [S072] 2026-12-28 부서가 하는 일(분류 제안 후보 설명)
    @PutMapping("/triage-departments/{id}/duty")
    public Map<String, UUID> setDuty(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody PipelineManagementDutyChangeRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        return Map.of("department_id", service.setDuty(RequestActor.from(request, auth), id, key, body).id());
    }

    @PostMapping("/pipelines/{id}/candidate-index")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, UUID> prepare(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return Map.of("pipeline_version_id", service.prepare(RequestActor.from(request, auth), id, key).id());
    }
}
