// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 한 곳에(locked), BLO는 이것을 부름
// [S107] 2027-01-01 framework CommandGuard 구현(기본 쓰기 템플릿은 업무 잠금으로 locked를 부름)
package com.ekl.common.support.blo;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

import com.ekl.common.support.CommandLock;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;

public interface CommandBlo extends com.ekl.framework.blo.CommandGuard {
    void lockOrganization(UUID organization);
    void lockOrganizationForQuery(UUID organization);
    void lockWork(UUID organization);
    void bumpPolicyEpoch(UUID organization);
    UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version);
    CommandResult once(SessionContext session, String operation, String key, byte[] hash,
                       int status, Supplier<CommandResult> command);

    /**
     * The fixed order of a command on one row: the organization lock, then the row (locked and read by {@code row},
     * which throws its own 404), then {@code access} (throws 404 or 403), then the version check (422 without a
     * version, 409 when it differs). Returns the row for the work that follows.
     */
    <T> T locked(SessionContext session, CommandLock lock, Supplier<T> row, Consumer<T> access,
                 ToLongFunction<T> version, Long expectedVersion);

    @Override
    default <T> T lockedForWork(SessionContext session, Supplier<T> row, Consumer<T> access,
                                ToLongFunction<T> version, Long expectedVersion) {
        return locked(session, CommandLock.WORK, row, access, version, expectedVersion);
    }
}
