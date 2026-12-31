// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조: 기본 조회와 명령 뼈대(조직 잠금 → 행 잠금 → 권한 → 버전 → 본 작업)
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.ReadScope;
import com.ekl.framework.dao.TableDao;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionContext;

/**
 * The base of a BLO over one table. Reads go through the DAO's permission-bound base queries. A command runs in the
 * fixed order: organization lock, row lock (404 when there is no row), {@link #requireAccess} (each BLO), version
 * check, then the work. Sign-in is checked by the Service before it calls the BLO; the BLO gets the session.
 * No transaction here: the calling Service opened it.
 */
public abstract class BaseBlo<T extends Record> implements ReadableBlo<T> {
    public enum Lock {
        /** The organization's business work lock. */
        WORK,
        /** Work lock and search-eligibility gate (who can read or search changes). */
        ORGANIZATION
    }

    private final TableDao<T> dao;
    private final CommandGate commands;

    protected BaseBlo(TableDao<T> dao, CommandGate commands) {
        this.dao = dao;
        this.commands = commands;
    }

    /** A read-only BLO (no commands). */
    protected BaseBlo(TableDao<T> dao) {
        this(dao, null);
    }

    public Optional<T> findReadable(ReadScope scope) {
        return dao.findReadable(scope);
    }

    /** The row {@code id} under a decision made for that same resource; another resource's decision reads nothing. */
    public Optional<T> findReadable(UUID id, ReadScope scope) {
        if (scope == null || id == null || !id.equals(scope.resourceId())) {
            return Optional.empty();
        }
        return dao.findReadable(scope);
    }

    public List<T> listReadable(ReadAccess access, Query<T> query) {
        return dao.findBySearch(access, query);
    }

    public long countReadable(ReadAccess access, Query<T> query) {
        return dao.countBySearch(access, query);
    }

    /** The session may change this row (404 or 403 otherwise). BLOs that run commands override this. */
    protected void requireAccess(SessionContext session, T row) {
        throw new UnsupportedOperationException(getClass().getSimpleName() + " has no commands");
    }

    /** {@code expectedVersion} null: the command takes no version (create-like commands on a parent row). */
    protected <R> R command(SessionContext session, UUID id, Long expectedVersion, Lock lock, Function<T, R> work) {
        var row = lockAndCheck(session, id, expectedVersion, lock);
        return work.apply(row);
    }

    /** Like {@link #command}, the work running once per idempotency key. */
    protected CommandResult commandOnce(SessionContext session, UUID id, Long expectedVersion, Lock lock,
                                        String operation, String key, byte[] hash, int status,
                                        Function<T, CommandResult> work) {
        var row = lockAndCheck(session, id, expectedVersion, lock);
        return commands.once(session, operation, key, hash, status, () -> work.apply(row));
    }

    protected TableDao<T> dao() {
        return dao;
    }

    protected CommandGate commands() {
        return commands;
    }

    private T lockAndCheck(SessionContext session, UUID id, Long expectedVersion, Lock lock) {
        if (commands == null) throw new IllegalStateException(getClass().getSimpleName() + " is read-only");
        if (lock == Lock.ORGANIZATION) {
            commands.lockOrganization(session.organizationId());
        } else {
            commands.lockWork(session.organizationId());
        }
        var row = dao.lockForUpdate(session.organizationId(), id)
                .orElseThrow(() -> new NotFoundException());
        requireAccess(session, row);
        if (expectedVersion != null) {
            CommandRules.requireVersion(dao.versionOf(row), expectedVersion);
        }
        return row;
    }
}
