// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조: 표 정보로 기본 SQL(권한 조회, 검색, insert, 버전 update, 조직 delete, 행 잠금)을 만듦
package com.ekl.framework.dao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;

/**
 * The base of every table DAO. The DAO names its table once ({@link Table}); at server start the column list is read
 * from {@code information_schema.columns} and the base statements below are prepared (debug log). A record component
 * without a column stops the start.
 *
 * <ul>
 *     <li>{@link #findReadable(ReadScope)}: one row under a permission decision. There is no read by id without one.</li>
 *     <li>{@link #findBySearch}/{@link #countBySearch}: lists from {@link Query} objects; the organization and
 *     permission conditions are always appended last (secured tables need a permission filter).</li>
 *     <li>{@link #insert}, {@link #updateVersioned} (0 rows is 409), {@link #delete} (the organization is required;
 *     tables that mark rows disposed override it), {@link #lockForUpdate}.</li>
 *     <li>{@link #readableBy(String, ReadAccess)}: the permission condition for hand-written SQL.</li>
 * </ul>
 */
public abstract class BaseDao<T extends Record> extends TableAccess<T> implements TableDao<T> {
    private volatile String readableSql;
    private volatile String lockSql;
    private volatile String deleteSql;

    protected BaseDao(JdbcClient jdbc, Table<T> table) {
        super(jdbc, table);
        if (table.access() == Table.Access.APPEND_ONLY) {
            throw new IllegalArgumentException(table + ": append-only tables use AppendOnlyDao");
        }
    }

    @Override
    void prepared() {
        var live = liveCondition() == null ? "" : " and " + liveCondition();
        var id = "t." + table().idColumn();
        readableSql = "select " + selectList() + " from " + from() + " where t." + resourceColumn() + " = :__resource"
                + live + " and ";
        if (table().idColumn() != null && organizationCondition() != null) {
            lockSql = "select " + selectList() + " from " + from() + " where " + id + " = :__id and "
                    + organizationCondition() + live + " for update of t";
            deleteSql = "delete from " + table().qualifiedName() + " t where " + id + " = :__id and "
                    + organizationCondition();
        }
    }

    private String resourceColumn() {
        return table().access() == Table.Access.SECURED ? table().resourceColumn() : table().idColumn();
    }

    @Override
    Map<String, String> baseStatements() {
        var statements = new LinkedHashMap<String, String>();
        if (table().access() == Table.Access.SECURED) statements.put("findReadable", readableSql + "<scope>");
        statements.put("findBySearch", searchShape());
        if (lockSql != null) {
            statements.put("lockForUpdate", lockSql);
            statements.put("delete", deleteSql);
        }
        if (table().idColumn() != null && table().versionColumn() != null && columns().contains(table().versionColumn())) {
            statements.put("updateVersioned", "update " + table().qualifiedName() + " set ..., "
                    + table().versionColumn() + " = " + table().versionColumn() + " + 1 where " + table().idColumn()
                    + " = :__id and " + table().versionColumn() + " = :__version");
        }
        return statements;
    }

    /** The row while the permission decision still holds (same policy revision, not blocked, not disposed). */
    public Optional<T> findReadable(ReadScope scope) {
        if (table().access() != Table.Access.SECURED) {
            throw new UnsupportedOperationException(table() + " is not secured: read it with findBySearch");
        }
        if (scope == null) return Optional.empty();
        columns();
        var condition = scope.condition("t." + table().resourceColumn());
        var parameters = new HashMap<String, Object>(condition.parameters());
        parameters.put("__resource", scope.resourceId());
        return jdbc().sql(readableSql + condition.sql()).params(parameters).query(rowMapper()).optional();
    }

    public List<T> findBySearch(ReadAccess access, Query<T> query) {
        var statement = search(access, query, false);
        return jdbc().sql(statement.sql()).params(statement.parameters()).query(rowMapper()).list();
    }

    public long countBySearch(ReadAccess access, Query<T> query) {
        var statement = search(access, query, true);
        return jdbc().sql(statement.sql()).params(statement.parameters()).query(Long.class).single();
    }

    public int insert(Values values) {
        return insertValues(values);
    }

    /**
     * {@code update ... set <values>, row_version = row_version + 1 where id = :id and row_version = :expected}.
     * Another change in between (0 rows) answers 409. Returns the new version.
     */
    public long updateVersioned(UUID id, long expectedVersion, Values set) {
        var version = table().versionColumn();
        if (version == null || table().idColumn() == null || !columns().contains(version)) {
            throw new UnsupportedOperationException(table() + " has no version column");
        }
        if (set.isEmpty()) throw new IllegalArgumentException("nothing to update");
        var assignments = new ArrayList<String>();
        var parameters = new HashMap<String, Object>();
        set.asMap().forEach((column, value) -> {
            if (!columns().contains(column) || column.equals(version) || column.equals(table().idColumn())) {
                throw new IllegalArgumentException(table().qualifiedName() + ": cannot set " + column);
            }
            if (value == Values.NOW) {
                assignments.add(column + " = now()");
            } else {
                assignments.add(column + " = :" + column);
                parameters.put(column, value);
            }
        });
        assignments.add(version + " = " + version + " + 1");
        parameters.put("__id", id);
        parameters.put("__version", expectedVersion);
        int updated = jdbc().sql("update " + table().qualifiedName() + " set " + String.join(", ", assignments)
                + " where " + table().idColumn() + " = :__id and " + version + " = :__version").params(parameters).update();
        if (updated == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return expectedVersion + 1;
    }

    /** Deletes the organization's row. Tables that keep disposed rows override this to mark them instead. */
    public int delete(UUID organizationId, UUID id) {
        requireRowStatements();
        return jdbc().sql(deleteSql).params(parameters(organizationId, id)).update();
    }

    /** Locks the organization's row for this transaction ({@code for update}); empty when there is none. */
    public Optional<T> lockForUpdate(UUID organizationId, UUID id) {
        requireRowStatements();
        return jdbc().sql(lockSql).params(parameters(organizationId, id)).query(rowMapper()).optional();
    }

    private void requireRowStatements() {
        columns();
        if (lockSql == null) {
            throw new UnsupportedOperationException(table() + ": no single id or organization column");
        }
    }

    /** The version of a row as the record carries it. */
    public long versionOf(T row) {
        var value = recordMapper().value(row, table().versionColumn());
        return value == null ? 0L : ((Number) value).longValue();
    }

    /**
     * The READ condition for hand-written SQL: {@code ... where <filters> and <readableBy("d", access)>}. Bind
     * {@link Condition#parameters()} with the statement's own.
     */
    protected Condition readableBy(String alias, ReadAccess access) {
        Identifiers.require(alias);
        var condition = access.condition(alias + "." + (table().access() == Table.Access.SECURED
                ? table().resourceColumn() : table().idColumn()));
        if (condition == null) throw new IllegalArgumentException("a permission filter is required");
        return condition;
    }

    /** One row by hand-written SQL with its own mapper (joins and projections the base statements do not cover). */
    protected <R> Optional<R> queryOne(String sql, Map<String, ?> parameters, RowMapper<R> mapper) {
        return jdbc().sql(sql).params(parameters).query(mapper).optional();
    }

    protected <R> List<R> queryList(String sql, Map<String, ?> parameters, RowMapper<R> mapper) {
        return jdbc().sql(sql).params(parameters).query(mapper).list();
    }
}
