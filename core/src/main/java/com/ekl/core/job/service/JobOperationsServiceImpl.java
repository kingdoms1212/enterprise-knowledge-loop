// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.job.service;

import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.job.JobOperations;

import com.ekl.core.job.blo.JobOperationsBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class JobOperationsServiceImpl implements JobOperationsService {
    private final CurrentSession sessions;
    private final JobOperationsBlo blo;

    JobOperationsServiceImpl(JobOperationsBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean available(RequestActor actor) {
        return blo.available(sessions.current(actor));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JobOperations.Dashboard dashboard(RequestActor actor) {
        return blo.dashboard(sessions.current(actor));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JobOperations.Job find(RequestActor actor, UUID id) {
        return blo.find(sessions.current(actor), id);
    }

    @Override
    public CommandResult retry(RequestActor actor, UUID id, String key, JobOperations.Retry request) {
        return blo.retry(sessions.current(actor), id, key, request);
    }
}
