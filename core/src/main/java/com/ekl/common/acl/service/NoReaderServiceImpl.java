// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.acl.blo.NoReaderBlo;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class NoReaderServiceImpl implements NoReaderService {
    private final NoReaderBlo blo;

    NoReaderServiceImpl(NoReaderBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> organizations() {
        return blo.organizations();
    }

    @Override
    @Transactional
    public int daily(UUID organization) {
        return blo.daily(organization);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<NoReader.Item> list(RequestActor actor) {
        return blo.list(actor);
    }

    @Override
    @Transactional
    public CommandResult resolve(RequestActor actor, UUID id, NoReader.Resolve input) {
        return blo.resolve(actor, id, input);
    }
}
