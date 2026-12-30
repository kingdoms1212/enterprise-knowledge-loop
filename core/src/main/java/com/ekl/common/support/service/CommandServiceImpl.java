// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
package com.ekl.common.support.service;

import java.util.UUID;
import java.util.function.Supplier;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.support.blo.CommandBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
class CommandServiceImpl implements CommandService {
    private final CommandBlo blo;

    CommandServiceImpl(CommandBlo blo) {
        this.blo = blo;
    }

    @Override
    public void lockOrganization(UUID organization) {
        blo.lockOrganization(organization);
    }

    @Override
    public void lockOrganizationForQuery(UUID organization) {
        blo.lockOrganizationForQuery(organization);
    }

    @Override
    public void lockWork(UUID organization) {
        blo.lockWork(organization);
    }

    @Override
    public void bumpPolicyEpoch(UUID organization) {
        blo.bumpPolicyEpoch(organization);
    }

    @Override
    public UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version) {
        return blo.enqueue(aggregateType, aggregateId, revision, event, actor, version);
    }

    @Override
    public CommandResult once(SessionContext session, String operation, String key, byte[] hash,
                              int status, Supplier<CommandResult> command) {
        return blo.once(session, operation, key, hash, status, command);
    }
}
