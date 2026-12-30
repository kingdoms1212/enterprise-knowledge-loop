// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.EmergencyAccess;
import com.ekl.common.acl.blo.EmergencyAccessBlo;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class EmergencyAccessServiceImpl implements EmergencyAccessService {
    private final EmergencyAccessBlo blo;

    EmergencyAccessServiceImpl(EmergencyAccessBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult request(RequestActor actor, EmergencyAccess.Request input) {
        return blo.request(actor, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<EmergencyAccess.Item> list(RequestActor actor, String state) {
        return blo.list(actor, state);
    }

    @Override
    @Transactional
    public CommandResult decide(RequestActor actor, UUID id, EmergencyAccess.Decision input) {
        return blo.decide(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult revoke(RequestActor actor, UUID id, EmergencyAccess.Close input) {
        return blo.revoke(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult cancel(RequestActor actor, UUID id, EmergencyAccess.Close input) {
        return blo.cancel(actor, id, input);
    }
}
