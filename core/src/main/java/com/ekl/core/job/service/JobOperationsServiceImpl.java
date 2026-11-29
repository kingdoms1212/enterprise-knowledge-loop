package com.ekl.core.job.service;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.job.JobOperations;

import com.ekl.core.job.blo.JobOperationsBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class JobOperationsServiceImpl implements JobOperationsService {
    private final JobOperationsBlo blo;

    JobOperationsServiceImpl(JobOperationsBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean available(RequestActor actor) {
        return blo.available(actor);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JobOperations.Dashboard dashboard(RequestActor actor) {
        return blo.dashboard(actor);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JobOperations.Job find(RequestActor actor, UUID id) {
        return blo.find(actor, id);
    }

    @Override
    @Transactional
    public CommandResult retry(RequestActor actor, UUID id, String key, JobOperations.Retry request) {
        return blo.retry(actor, id, key, request);
    }
}
