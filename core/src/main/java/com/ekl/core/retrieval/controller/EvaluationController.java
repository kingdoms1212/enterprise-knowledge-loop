// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.core.retrieval.controller;

import java.util.Map;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.retrieval.Evaluation;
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

    EvaluationController(EvaluationService service) {
        this.service = service;
    }

    @PostMapping("/eval-sets")
    public Map<String, UUID> loadSet(HttpServletRequest request, Authentication auth, @RequestBody Evaluation.SetInput body) {
        return Map.of("eval_set_id", service.loadSet(RequestActor.from(request, auth), body));
    }

    @PostMapping("/pipelines/{id}/eval-runs")
    public Evaluation.RunResult run(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                    @RequestBody Evaluation.RunInput body) {
        return service.run(RequestActor.from(request, auth), id, body);
    }
}
