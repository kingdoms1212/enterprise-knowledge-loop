// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 여러 표를 합쳐 읽기만 하는 DAO의 바탕(쓰기·행 잠금 없음)
package com.ekl.framework.dao;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The base of a read-only DAO: screen lists, counts and lookups that join tables owned by other DAOs. It owns no
 * table, so it has no insert, update, delete or exclusive row lock ({@code for update}): a statement with one is
 * refused before it runs. A change goes to the owner DAO of the table ({@link Table}). A shared lock
 * ({@code for share}) is a read: it keeps a referenced row (a template, a department) from changing until the
 * command's transaction ends.
 */
public abstract class QueryDao {
    private static final Pattern WRITE = Pattern.compile(
            "(?is)\\b(insert\\s+into|delete\\s+from|merge\\s+into|truncate|update\\s+[a-z_]+\\.[a-z_]+\\b"
                    + "|for\\s+(no\\s+key\\s+)?update)\\b");

    private final JdbcClient jdbc;

    protected QueryDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A read statement. Writes and exclusive locks belong to the owner DAO of the table and are refused here. */
    protected JdbcClient.StatementSpec sql(String sql) {
        requireRead(sql);
        return jdbc.sql(sql);
    }

    /**
     * The READ condition on {@code resourceExpression} (an alias and its id column, {@code "d.id"}) for hand-written
     * SQL: {@code ... where <filters> and <condition>}. Bind {@link Condition#parameters()} with the statement's own.
     */
    protected Condition readableBy(String resourceExpression, ReadAccess access) {
        var condition = access.condition(resourceExpression);
        if (condition == null) throw new IllegalArgumentException("a permission filter is required");
        return condition;
    }

    protected <R> Optional<R> queryOne(String sql, Map<String, ?> parameters, RowMapper<R> mapper) {
        return sql(sql).params(parameters).query(mapper).optional();
    }

    protected <R> List<R> queryList(String sql, Map<String, ?> parameters, RowMapper<R> mapper) {
        return sql(sql).params(parameters).query(mapper).list();
    }

    static void requireRead(String sql) {
        var found = WRITE.matcher(sql);
        if (found.find()) {
            throw new IllegalStateException("QueryDao reads only (" + found.group(1).strip()
                    + "): write through the owner DAO of the table");
        }
    }
}
