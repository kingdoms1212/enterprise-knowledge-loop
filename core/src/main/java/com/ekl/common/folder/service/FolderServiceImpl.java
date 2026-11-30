// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.folder.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.folder.FolderSummary;
import com.ekl.common.folder.blo.FolderBlo;
import com.ekl.framework.service.BaseService;
import com.ekl.common.acl.ResourceReadScope;
import org.springframework.stereotype.Service;

@Service
class FolderServiceImpl extends BaseService<FolderSummary, ResourceReadScope> implements FolderService {
    private final FolderBlo blo;

    FolderServiceImpl(FolderBlo blo) {
        this.blo = blo;
    }

    @Override
    protected Optional<FolderSummary> read(UUID id, ResourceReadScope scope) {
        return blo.findReadable(id, scope);
    }
}
