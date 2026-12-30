// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
package com.ekl.common.document.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.common.document.blo.DocumentBlo;
import com.ekl.framework.dao.ReadScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DocumentServiceImpl implements DocumentService {
    private final DocumentBlo blo;

    DocumentServiceImpl(DocumentBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DocumentSummary> findReadable(UUID id, ReadScope scope) {
        return blo.findReadable(id, scope);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentVersionSummary> findReadableVersions(UUID id, ReadScope scope) {
        return blo.findReadableVersions(id, scope);
    }
}
