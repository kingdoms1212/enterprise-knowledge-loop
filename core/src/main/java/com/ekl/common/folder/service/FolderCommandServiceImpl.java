// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.folder.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.folder.FolderChange;
import com.ekl.common.folder.blo.FolderCommandBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FolderCommandServiceImpl implements FolderCommandService {
    private final FolderCommandBlo blo;

    FolderCommandServiceImpl(FolderCommandBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, FolderChange.Create input) {
        return blo.create(actor, key, input);
    }

    @Override
    @Transactional
    public CommandResult rename(RequestActor actor, UUID id, FolderChange.Rename input) {
        return blo.rename(actor, id, input);
    }

    @Override
    @Transactional
    public void archive(RequestActor actor, UUID id) {
        blo.archive(actor, id);
    }
}
