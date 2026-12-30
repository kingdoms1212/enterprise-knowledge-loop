// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.folder.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.folder.FolderChange;
import com.ekl.common.folder.blo.FolderCommandBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FolderCommandServiceImpl implements FolderCommandService {
    private final CurrentSession sessions;
    private final FolderCommandBlo blo;

    FolderCommandServiceImpl(FolderCommandBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, FolderChange.Create input) {
        return blo.create(sessions.current(actor), key, input);
    }

    @Override
    @Transactional
    public CommandResult rename(RequestActor actor, UUID id, FolderChange.Rename input) {
        return blo.rename(sessions.current(actor), id, input);
    }

    @Override
    @Transactional
    public void archive(RequestActor actor, UUID id) {
        blo.archive(sessions.current(actor), id);
    }
}
