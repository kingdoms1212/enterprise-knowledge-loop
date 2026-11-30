// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.document.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.common.acl.ResourceReadScope;

public interface DocumentService {
    List<DocumentVersionSummary> findReadableVersions(UUID id, ResourceReadScope scope);

    Optional<DocumentSummary> findReadable(UUID id, ResourceReadScope scope);
}
