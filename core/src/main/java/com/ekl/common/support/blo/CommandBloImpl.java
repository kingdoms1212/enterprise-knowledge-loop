// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교) 한 곳
package com.ekl.common.support.blo;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

import com.ekl.common.support.CommandLock;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.dao.CommandDao;
import com.ekl.common.support.dao.OutboxDao;
import org.springframework.stereotype.Component;

@Component
class CommandBloImpl implements CommandBlo {
    private final CommandDao dao;
    private final OutboxDao outbox;

    CommandBloImpl(CommandDao dao, OutboxDao outbox) {
        this.dao = dao;
        this.outbox = outbox;
    }

    @Override
    public void lockOrganization(UUID organization) {
        dao.lockOrganization(organization);
    }

    @Override
    public void lockOrganizationForQuery(UUID organization) {
        dao.lockOrganizationForQuery(organization);
    }

    @Override
    public void lockWork(UUID organization) {
        dao.lockWork(organization);
    }

    @Override
    public void bumpPolicyEpoch(UUID organization) {
        dao.bumpPolicyEpoch(organization);
    }

    @Override
    public UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version) {
        return outbox.enqueue(aggregateType, aggregateId, revision, event, actor, version);
    }

    @Override
    public CommandResult once(SessionContext session, String operation, String key, byte[] hash,
                              int status, Supplier<CommandResult> command) {
        var normalizedKey = CommandRules.required(key, 255);
        var assignmentHash = CommandRules.digest(session.assignmentId(), hash);
        if (!dao.claim(session, operation, normalizedKey, assignmentHash)) {
            return dao.replay(session, operation, normalizedKey, assignmentHash);
        }
        var result = command.get();
        dao.complete(session, operation, normalizedKey, status, result);
        return result;
    }

    @Override
    public <T> T locked(SessionContext session, CommandLock lock, Supplier<T> row, Consumer<T> access,
                        ToLongFunction<T> version, Long expectedVersion) {
        switch (lock) {
            case WORK -> lockWork(session.organizationId());
            case ORGANIZATION -> lockOrganization(session.organizationId());
            case NONE -> {
            }
        }
        var locked = row.get();
        access.accept(locked);
        CommandRules.requireVersion(version.applyAsLong(locked), expectedVersion);
        return locked;
    }
}
