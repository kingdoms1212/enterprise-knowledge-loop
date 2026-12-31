// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.issue.controller;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.exception.TooLargeException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.RequestActor;
import com.ekl.core.issue.service.IssueIntakeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/issues")
class IssueIntakeController {
    private final IssueIntakeService voices;

    IssueIntakeController(IssueIntakeService voices) {
        this.voices = voices;
    }

    @PostMapping("/intake")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> intake(HttpServletRequest request, Authentication auth,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody IntakeChangeIntakeRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = voices.intake(RequestActor.from(request, auth), key, input);
        return Map.of("issue_id", result.id(), "job_id", result.jobId(), "row_version", result.rowVersion());
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("isAuthenticated()")
    public IntakeChangeImportResultResponse importCsv(HttpServletRequest request, Authentication auth,
                                          @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                          @RequestParam("file") MultipartFile file,
                                          @RequestParam(value = "department_id", required = false) UUID department) {
        if (file.getSize() > 512 * 1024) throw new TooLargeException();
        String csv;
        try {
            csv = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.getBytes())).toString();
        } catch (IOException failure) {
            throw new UnprocessableException();
        }
        return IssueConverter.response(voices.importCsv(RequestActor.from(request, auth), key, department, csv));
    }

    @PostMapping("/{id}/triage")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> triage(HttpServletRequest request, Authentication auth, @PathVariable("id") UUID id,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @RequestBody IntakeChangeTriageRequest inputRequest) {
        var input = IssueConverter.model(inputRequest);
        var result = voices.triage(RequestActor.from(request, auth), id, key, input);
        return Map.of("issue_id", result.id(), "row_version", result.rowVersion());
    }
}
