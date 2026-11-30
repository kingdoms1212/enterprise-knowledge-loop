// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.document.dao;

import java.util.List;
import java.util.Optional;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.common.acl.ResourceReadScope;

public interface DocumentDao {
    List<DocumentVersionSummary> findReadableVersions(ResourceReadScope scope);

    Optional<DocumentSummary> findReadable(ResourceReadScope scope);
}
