// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
package com.ekl.common.document.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.framework.dao.ReadScope;
import org.springframework.stereotype.Component;

@Component
class DocumentBloImpl implements DocumentBlo {
    private final DocumentDao dao;

    DocumentBloImpl(DocumentDao dao) {
        this.dao = dao;
    }

    @Override
    public Optional<DocumentSummary> findReadable(UUID id, ReadScope scope) {
        return matches(id, scope) ? dao.findSummary(scope) : Optional.empty();
    }

    @Override
    public List<DocumentVersionSummary> findReadableVersions(UUID id, ReadScope scope) {
        return matches(id, scope) ? dao.findVersions(scope) : List.of();
    }

    private static boolean matches(UUID id, ReadScope scope) {
        return scope != null && id != null && id.equals(scope.resourceId());
    }
}
