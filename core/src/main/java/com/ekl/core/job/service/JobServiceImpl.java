// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.core.job.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.JobSummary;
import com.ekl.core.job.blo.JobBlo;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
class JobServiceImpl implements JobService {
    private final JobBlo blo;

    JobServiceImpl(JobBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<JobSummary> findOutboxJob(UUID aggregateId, UUID eventId) {
        return blo.findOutboxJob(aggregateId, eventId);
    }
}
