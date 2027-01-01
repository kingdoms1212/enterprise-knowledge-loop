// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.acl.blo.NoReaderBlo;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class NoReaderServiceImpl implements NoReaderService {
    private final CurrentSession sessions;
    private final NoReaderBlo blo;

    NoReaderServiceImpl(NoReaderBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> organizations() {
        return blo.organizations();
    }

    @Override
    public int daily(UUID organization) {
        return blo.daily(organization);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<NoReader.Item> list(RequestActor actor) {
        return blo.list(sessions.current(actor));
    }

    @Override
    public CommandResult resolve(RequestActor actor, UUID id, NoReader.Resolve input) {
        return blo.resolve(sessions.current(actor), id, input);
    }
}
