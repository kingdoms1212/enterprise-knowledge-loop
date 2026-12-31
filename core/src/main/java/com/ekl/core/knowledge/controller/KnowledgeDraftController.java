// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.knowledge.controller;

import java.util.Map;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.knowledge.service.KnowledgeDraftService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge")
class KnowledgeDraftController {
    private final KnowledgeDraftService knowledge;

    KnowledgeDraftController(KnowledgeDraftService knowledge) {
        this.knowledge = knowledge;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> create(HttpServletRequest request, Authentication auth,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody NewKnowledgeRequest inputRequest) {
        var input = KnowledgeConverter.model(inputRequest);
        var draft = knowledge.create(RequestActor.from(request, auth), key, input);
        return Map.of("knowledge_id", draft.knowledgeId(), "version_id", draft.versionId(), "row_version", 0);
    }

    /** Opens a revision draft of the active published version (or returns the open one). */
    @PostMapping("/{id}/versions/{version}/revise")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> revise(HttpServletRequest request, Authentication auth,
                                      @org.springframework.web.bind.annotation.PathVariable("id") java.util.UUID id,
                                      @org.springframework.web.bind.annotation.PathVariable("version") java.util.UUID version) {
        var draft = knowledge.revise(RequestActor.from(request, auth), id, version);
        return Map.of("knowledge_id", draft.knowledgeId(), "version_id", draft.versionId());
    }
}
