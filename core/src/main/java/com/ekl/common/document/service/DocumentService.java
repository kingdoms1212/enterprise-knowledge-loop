// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조: 권한 판정 결과는 ReadScope로
package com.ekl.common.document.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.framework.dao.ReadScope;

public interface DocumentService {
    List<DocumentVersionSummary> findReadableVersions(UUID id, ReadScope scope);

    Optional<DocumentSummary> findReadable(UUID id, ReadScope scope);
}
