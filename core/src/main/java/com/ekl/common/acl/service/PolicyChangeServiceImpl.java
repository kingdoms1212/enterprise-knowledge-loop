package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.acl.PolicyChange;

import com.ekl.common.acl.blo.PolicyChangeBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyChangeServiceImpl implements PolicyChangeService {
    private final PolicyChangeBlo blo;

    PolicyChangeServiceImpl(PolicyChangeBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PolicyChange.View view(RequestActor actor, String kind, UUID id) {
        return blo.view(actor, kind, id);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PolicyChange.Preview preview(RequestActor actor, String kind, UUID id, PolicyChange.Edit edit) {
        return blo.preview(actor, kind, id, edit);
    }

    @Override
    @Transactional
    public PolicyChange.Result apply(RequestActor actor, String kind, UUID id, PolicyChange.Apply request) {
        return blo.apply(actor, kind, id, request);
    }

    @Override
    @Transactional
    public PolicyChange.Result move(RequestActor actor, String kind, UUID id, PolicyChange.Move request) {
        return blo.move(actor, kind, id, request);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<PolicyChange.Pending> pending(RequestActor actor) {
        return blo.pending(actor);
    }

    @Override
    @Transactional
    public PolicyChange.Pending decide(RequestActor actor, UUID id, PolicyChange.Decision input) {
        return blo.decide(actor, id, input);
    }
}
