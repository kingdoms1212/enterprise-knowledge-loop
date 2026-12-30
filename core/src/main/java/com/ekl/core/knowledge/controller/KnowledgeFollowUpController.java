// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
package com.ekl.core.knowledge.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.core.knowledge.service.KnowledgeFollowUpService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("isAuthenticated()")
class KnowledgeFollowUpController {
    private final KnowledgeFollowUpService service;

    KnowledgeFollowUpController(KnowledgeFollowUpService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/knowledge-candidates")
    public List<KnowledgeFollowUp.Candidate> candidates(HttpServletRequest request, Authentication auth) {
        return service.candidates(RequestActor.from(request, auth));
    }

    @PostMapping("/api/v1/knowledge-candidates/{id}/promote")
    public KnowledgeFollowUp.Promoted promote(HttpServletRequest request, Authentication auth,
                                              @PathVariable("id") UUID id,
                                              @RequestBody KnowledgeFollowUp.Promote input) {
        return service.promote(RequestActor.from(request, auth), id, input);
    }

    @PostMapping("/api/v1/knowledge-candidates/{id}/dismiss")
    public Map<String, Object> dismiss(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody KnowledgeFollowUp.Dismiss input) {
        var result = service.dismiss(RequestActor.from(request, auth), id, input);
        return Map.of("candidate_id", result.id(), "row_version", result.rowVersion());
    }

    @GetMapping("/api/v1/knowledge/review-due")
    public List<KnowledgeFollowUp.ReviewDue> reviewDue(HttpServletRequest request, Authentication auth) {
        return service.reviewDue(RequestActor.from(request, auth));
    }

    @PostMapping("/api/v1/knowledge/{knowledge}/versions/{version}/review-complete")
    public Map<String, Object> completeReview(HttpServletRequest request, Authentication auth,
                                              @PathVariable("knowledge") UUID knowledge,
                                              @PathVariable("version") UUID version,
                                              @RequestBody KnowledgeFollowUp.ReviewComplete input) {
        var result = service.completeReview(RequestActor.from(request, auth), knowledge, version, input);
        return Map.of("version_id", result.id(), "row_version", result.rowVersion());
    }
}
