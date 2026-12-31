// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 쓰기 템플릿: create(권한 → 검사 → insert), update·delete(업무 잠금 → 행 잠금 → 권한 → 버전 → 검사 → 쓰기)
package com.ekl.framework.blo;

import java.util.UUID;

import com.ekl.framework.dao.TableDao;
import com.ekl.framework.dao.Values;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionContext;

/**
 * The write template of a BLO over one table, written once on top of {@link BaseBloImpl}. Every write runs the
 * fixed command order of {@link CommandGuard}. A business BLO names its {@link #writeAction()} and
 * {@link #version}, and overrides {@link #requireCreate}, {@link #validate} or a whole write where its table has
 * more rules (a state change, an approval, a row that is marked instead of deleted).
 */
public abstract class BaseCrudBloImpl<T extends Record> extends BaseBloImpl<T> implements BaseCrudBlo<T> {
    private final TableDao<T> dao;
    private final CommandGuard commands;

    protected BaseCrudBloImpl(TableDao<T> dao, ResourcePermissions permissions, ReadAudit audit,
                              CommandGuard commands) {
        super(dao, permissions, audit);
        this.dao = dao;
        this.commands = commands;
    }

    /** The action a change of a row needs (WRITE, DOCUMENT_MANAGE, ...). */
    protected abstract String writeAction();

    /** The row's version (row_version). */
    protected abstract long version(T row);

    /** The session may add such a row (403 otherwise). Nothing may be added unless the BLO says who may. */
    protected void requireCreate(SessionContext session, Values values) {
        throw new ForbiddenException();
    }

    /**
     * The values of the new row as they are inserted: a BLO adds what the session decides (organization, author).
     * Default: as given, with the new id.
     */
    protected Values prepareCreate(SessionContext session, Values values) {
        return values;
    }

    /** Checks the values against the row before writing ({@code row} is null on create). Default: no checks. */
    protected void validate(SessionContext session, T row, Values values) {
    }

    @Override
    public T create(SessionContext session, Values values) {
        requireCreate(session, values);
        validate(session, null, values);
        var id = UUID.randomUUID();
        dao.insert(prepareCreate(session, values.and(table().idColumn(), id)));
        return dao.lockForUpdate(session.organizationId(), id).orElseThrow(NotFoundException::new);
    }

    @Override
    public T update(SessionContext session, UUID id, long expectedVersion, Values values) {
        var row = locked(session, id, expectedVersion);
        validate(session, row, values);
        dao.updateVersioned(id, expectedVersion, values);
        return dao.lockForUpdate(session.organizationId(), id).orElseThrow(NotFoundException::new);
    }

    @Override
    public void delete(SessionContext session, UUID id, long expectedVersion) {
        locked(session, id, expectedVersion);
        dao.delete(session.organizationId(), id);
    }

    /** The row locked in the command order: work lock, row lock (404), {@link #requireWrite} (403), version (409). */
    protected T locked(SessionContext session, UUID id, long expectedVersion) {
        return commands.lockedForWork(session,
                () -> dao.lockForUpdate(session.organizationId(), id).orElseThrow(NotFoundException::new),
                row -> requireWrite(session, id, row), this::version, expectedVersion);
    }

    /** The session may change the row: the permission layer's {@link #writeAction()} on a secured table. */
    protected void requireWrite(SessionContext session, UUID id, T row) {
        if (!secured() || !permissions().check(session, id, resourceType(), writeAction()).allowed()) {
            throw new ForbiddenException();
        }
    }

    protected TableDao<T> tableDao() {
        return dao;
    }

    protected CommandGuard commands() {
        return commands;
    }
}
