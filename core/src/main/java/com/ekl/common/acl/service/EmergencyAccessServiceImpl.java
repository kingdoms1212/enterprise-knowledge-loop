package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.EmergencyAccess;
import com.ekl.common.acl.blo.EmergencyAccessBlo;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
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
