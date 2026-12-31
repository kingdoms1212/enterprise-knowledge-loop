// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.core.issue.controller;

import com.ekl.framework.web.Convert;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.issue.service.IssueCollaborationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("isAuthenticated()")
class IssueCollaborationController {
    private final IssueCollaborationService collaboration;

    IssueCollaborationController(IssueCollaborationService collaboration) {
        this.collaboration = collaboration;
    }

    @GetMapping("/issues/{id}/department-tasks")
    public IssueCollaborationTasksResponse forIssue(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return IssueConverter.response(collaboration.forIssue(RequestActor.from(request, auth), id));
    }

    @GetMapping("/department-tasks")
    public List<IssueCollaborationTaskResponse> received(HttpServletRequest request, Authentication auth) {
        return Convert.list(collaboration.received(RequestActor.from(request, auth)), IssueConverter::response);
    }

    @PostMapping("/issues/{id}/department-tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> request(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                       @RequestBody IssueCollaborationRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = collaboration.request(RequestActor.from(request, auth), id, key, input);
        return Map.of("task_id", result.id(), "row_version", result.rowVersion());
    }

    @PostMapping("/department-tasks/{id}/{command:accept|start|complete|return|cancel|request}")
    public Map<String, Object> transition(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                          @PathVariable("command") String command,
                                          @RequestBody IssueCollaborationTransitionRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = collaboration.transition(RequestActor.from(request, auth), id, command, input);
        return Map.of("task_id", result.id(), "row_version", result.rowVersion());
    }

    @GetMapping("/department-tasks/{id}/records")
    public IssueCollaborationRecordsResponse records(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id) {
        return IssueConverter.response(collaboration.records(RequestActor.from(request, auth), id));
    }

    @PostMapping("/department-tasks/{id}/opinions")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> opinion(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody IssueCollaborationOpinionRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        return Map.of("id", collaboration.opinion(RequestActor.from(request, auth), id, input));
    }

    @PostMapping("/department-tasks/{id}/actions")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> action(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody IssueCollaborationActionRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        return Map.of("id", collaboration.action(RequestActor.from(request, auth), id, input));
    }

    @PostMapping("/department-tasks/{id}/references")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> reference(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                       @RequestBody IssueCollaborationReferenceRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        return Map.of("id", collaboration.reference(RequestActor.from(request, auth), id, input));
    }
}
