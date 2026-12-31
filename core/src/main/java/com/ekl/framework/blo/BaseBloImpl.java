// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 조회 템플릿: get(권한 판정 → 그 판정으로 행 조회 → 열람 감사), list(권한 조건 + 검색 + 쪽)
package com.ekl.framework.blo;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.QueryOrder;
import com.ekl.framework.dao.QueryPage;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.ReadDao;
import com.ekl.framework.dao.ReadScope;
import com.ekl.framework.dao.SearchCondition;
import com.ekl.framework.dao.Table;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.page.PageCursor;
import com.ekl.framework.session.SessionContext;

/**
 * The read template of a BLO over one table, written once. A business BLO extends it, names its
 * {@link #resourceType()} and keeps only its own methods.
 *
 * <ul>
 *     <li>{@link #get}: secured tables ask the permission layer, read the row under that decision (no read by id
 *     without one) and record the read, allowed or refused; rows secured through another resource use the READ
 *     condition of lists instead. An emergency grant reads nothing here: business
 *     details that allow it say so in their own methods. Open tables read the organization's row.</li>
 *     <li>{@link #list}: the permission condition (secured) or the organization (open), the query's own
 *     conditions, then a page of {@code limit} rows.</li>
 * </ul>
 * No transaction here: the calling Service opened it.
 */
public abstract class BaseBloImpl<T extends Record> implements BaseBlo<T> {
    private final ReadDao<T> dao;
    private final ResourcePermissions permissions;
    private final ReadAudit audit;

    protected BaseBloImpl(ReadDao<T> dao, ResourcePermissions permissions, ReadAudit audit) {
        this.dao = dao;
        this.permissions = permissions;
        this.audit = audit;
    }

    /** The resource type the permission layer knows this table's rows by (DOCUMENT, CASE, ...). */
    protected abstract String resourceType();

    @Override
    public Optional<T> get(SessionContext session, UUID id) {
        if (id == null) return Optional.empty();
        if (!secured()) {
            return dao.findBySearch(organizationAccess(session), byId(id)).stream().findFirst();
        }
        if (!table().idColumn().equals(table().resourceColumn())) {
            // Rows secured through another resource (a distribution through its knowledge version): the READ
            // condition of lists decides, so several rows of one resource are never read as one.
            return dao.findBySearch(permissions.readFilter(session), byId(id)).stream().findFirst();
        }
        var decision = permissions.checkRead(session, id, resourceType());
        var row = decision.allowed() && !decision.emergency() && ReadScope.isFor(decision.scope(), id)
                ? dao.findReadable(decision.scope()) : Optional.<T>empty();
        audit.recordRead(session, id, resourceType(), decision, row.isPresent());
        return row;
    }

    @Override
    public CursorPage<T> list(SessionContext session, Query<T> query, String cursor, int limit) {
        int size = PageCursor.limit(limit);
        var position = PageCursor.decode(cursor, 1);
        int offset = position == null ? 0 : offset(position[0]);
        var ordered = query.order().isEmpty() && table().idColumn() != null
                ? query.orderBy(QueryOrder.asc(table().idColumn())) : query;
        var access = secured() ? permissions.readFilter(session) : organizationAccess(session);
        var rows = dao.findBySearch(access, ordered.page(new QueryPage(offset, size + 1)));
        return CursorPage.of(rows, size, row -> row, row -> PageCursor.encode(offset + size));
    }

    protected ReadDao<T> dao() {
        return dao;
    }

    protected ResourcePermissions permissions() {
        return permissions;
    }

    protected Table<T> table() {
        return dao.table();
    }

    protected boolean secured() {
        return table().access() == Table.Access.SECURED;
    }

    /** The organization condition of an open table (none for system tables without an organization column). */
    protected ReadAccess organizationAccess(SessionContext session) {
        return table().organizationColumn() == null ? ReadAccess.byKey() : ReadAccess.organization(session.organizationId());
    }

    private Query<T> byId(UUID id) {
        return Query.<T>all().where(SearchCondition.equalTo(table().idColumn(), id)).page(QueryPage.first(1));
    }

    private static int offset(String value) {
        try {
            int offset = Integer.parseInt(value);
            if (offset < 0) throw PageCursor.invalid();
            return offset;
        } catch (NumberFormatException failure) {
            throw PageCursor.invalid();
        }
    }
}
