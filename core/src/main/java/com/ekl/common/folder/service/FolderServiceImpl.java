// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S107] 2027-01-01 폴더 객체별 Service(FolderService를 이름 바꿈), 기본 조회는 BaseService
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.common.folder.service;

import com.ekl.common.folder.FolderChange;
import com.ekl.common.folder.FolderSummary;
import com.ekl.common.folder.blo.FolderBlo;
import com.ekl.common.folder.blo.FolderCommandBlo;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.service.BaseServiceImpl;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class FolderServiceImpl extends BaseServiceImpl<FolderSummary, FolderBlo> implements FolderService {
    private final FolderCommandBlo commands;

    FolderServiceImpl(CurrentSession sessions, FolderBlo blo, FolderCommandBlo commands) {
        super(sessions, blo);
        this.commands = commands;
    }

    @Override
    public CommandResult create(RequestActor actor, String key, FolderChange.Create input) {
        return commands.create(session(actor), key, input);
    }

    @Override
    public CommandResult rename(RequestActor actor, UUID id, FolderChange.Rename input) {
        return commands.rename(session(actor), id, input);
    }

    @Override
    public void archive(RequestActor actor, UUID id) {
        commands.archive(session(actor), id);
    }
}
