// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
// [S108] 2027-01-01 평가 실행은 트랜잭션 없는 흐름(EvaluationRunFlow)으로 받음
package com.ekl.core.retrieval.controller;

import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.flow.EvaluationRunFlow;
import com.ekl.core.retrieval.service.EvaluationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class EvaluationController {
    private final EvaluationService service;
    private final EvaluationRunFlow runs;

    EvaluationController(EvaluationService service, EvaluationRunFlow runs) {
        this.service = service;
        this.runs = runs;
    }

    @PostMapping("/eval-sets")
    public Map<String, UUID> loadSet(HttpServletRequest request, Authentication auth, @RequestBody EvaluationSetInputRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        return Map.of("eval_set_id", service.loadSet(RequestActor.from(request, auth), body));
    }

    @PostMapping("/feedback/{id}/eval-items")
    public EvaluationPromotedResponse promote(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody EvaluationPromoteInputRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        return RetrievalConverter.response(service.promote(RequestActor.from(request, auth), id, body));
    }

    @PostMapping("/pipelines/{id}/eval-runs")
    public EvaluationRunResultResponse run(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @RequestBody EvaluationRunInputRequest bodyRequest) {
        var body = RetrievalConverter.model(bodyRequest);
        return RetrievalConverter.response(runs.run(RequestActor.from(request, auth), id, body));
    }
}
