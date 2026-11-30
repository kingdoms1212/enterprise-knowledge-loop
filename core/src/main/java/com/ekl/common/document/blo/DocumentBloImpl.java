// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.document.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.framework.blo.BaseBlo;
import com.ekl.common.acl.ResourceReadScope;
import org.springframework.stereotype.Component;

@Component
class DocumentBloImpl extends BaseBlo<DocumentSummary, ResourceReadScope> implements DocumentBlo {
    private final DocumentDao dao;

    DocumentBloImpl(DocumentDao dao) {
        super(ResourceReadScope::resourceId);
        this.dao = dao;
    }

    @Override
    protected Optional<DocumentSummary> load(ResourceReadScope scope) {
        return dao.findReadable(scope);
    }

    @Override
    public List<DocumentVersionSummary> findReadableVersions(UUID id, ResourceReadScope scope) {
        if (scope == null || !scope.resourceId().equals(id)) {
            return List.of();
        }
        return dao.findReadableVersions(scope);
    }
}
