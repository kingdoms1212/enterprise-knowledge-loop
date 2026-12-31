// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
package com.ekl.common.folder.controller;

import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.folder.service.FolderCommandService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/document-folders")
class FolderCommandController {
    private final FolderCommandService folders;

    FolderCommandController(FolderCommandService folders) {
        this.folders = folders;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> create(HttpServletRequest request, Authentication authentication,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody FolderChangeCreateRequest inputRequest) {
        var input = FolderConverter.model(inputRequest);
        var result = folders.create(RequestActor.from(request, authentication), key, input);
        return Map.of("folder_id", result.id(), "row_version", result.rowVersion());
    }

    @PatchMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> rename(HttpServletRequest request, Authentication authentication,
                                     @PathVariable("id") UUID id, @RequestBody FolderChangeRenameRequest inputRequest) {
        var input = FolderConverter.model(inputRequest);
        var result = folders.rename(RequestActor.from(request, authentication), id, input);
        return Map.of("folder_id", result.id(), "row_version", result.rowVersion());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("isAuthenticated()")
    public void archive(HttpServletRequest request, Authentication authentication, @PathVariable("id") UUID id) {
        folders.archive(RequestActor.from(request, authentication), id);
    }
}
