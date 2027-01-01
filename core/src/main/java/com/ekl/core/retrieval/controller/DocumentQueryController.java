// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
// [S108] 2027-01-01 질의는 트랜잭션 없는 흐름(DocumentQueryFlow)으로 받음
package com.ekl.core.retrieval.controller;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.flow.DocumentQueryFlow;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rag/queries")
class DocumentQueryController {
    private final DocumentQueryFlow queries;

    DocumentQueryController(DocumentQueryFlow queries) {
        this.queries = queries;
    }

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public DocumentQueryResponse query(@RequestBody DocumentQueryRequest inputRequest, HttpServletRequest request, Authentication authentication) {
        var input = RetrievalConverter.model(inputRequest);
        return RetrievalConverter.response(queries.query(RequestActor.from(request, authentication), input));
    }
}
