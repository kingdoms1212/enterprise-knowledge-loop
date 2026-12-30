// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.job.service;

import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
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
