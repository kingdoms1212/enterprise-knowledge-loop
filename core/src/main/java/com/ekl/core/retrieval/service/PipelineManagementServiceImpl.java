package com.ekl.core.retrieval.service;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.retrieval.PipelineManagement;

import com.ekl.core.retrieval.blo.PipelineManagementBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PipelineManagementServiceImpl implements PipelineManagementService {
    private final PipelineManagementBlo blo;

    PipelineManagementServiceImpl(PipelineManagementBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PipelineManagement.Overview overview(RequestActor actor) {
        return blo.overview(actor);
    }

    @Override
    @Transactional
    public CommandResult change(RequestActor actor, UUID version, String key, boolean rollback, PipelineManagement.Switch body) {
        return blo.change(actor, version, key, rollback, body);
    }
}
