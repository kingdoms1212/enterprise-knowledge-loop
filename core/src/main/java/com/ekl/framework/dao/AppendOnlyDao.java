// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 감사·이력·상태 전이·결재 기록 표는 insert와 조회만
package com.ekl.framework.dao;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The base of audit, history, state transition and approval record DAOs: rows are added and read, never changed
 * or deleted, so there is no update or delete here. Reads are limited to the organization.
 */
public abstract class AppendOnlyDao<T extends Record> extends TableAccess<T> {
    protected AppendOnlyDao(JdbcClient jdbc, Table<T> table) {
        super(jdbc, table);
        if (table.access() != Table.Access.APPEND_ONLY) {
            throw new IllegalArgumentException(table + ": declare it appendOnly()");
        }
    }

    @Override
    Map<String, String> baseStatements() {
        var statements = new LinkedHashMap<String, String>();
        statements.put("findBySearch", searchShape());
        statements.put("insert", "insert into " + table().qualifiedName() + " (<values>) values (...)");
        return statements;
    }

    public int insert(Values values) {
        return insertValues(values);
    }

    public List<T> findBySearch(ReadAccess access, Query<T> query) {
        var statement = search(access, query, false);
        return jdbc().sql(statement.sql()).params(statement.parameters()).query(rowMapper()).list();
    }

    public long countBySearch(ReadAccess access, Query<T> query) {
        var statement = search(access, query, true);
        return jdbc().sql(statement.sql()).params(statement.parameters()).query(Long.class).single();
    }
}
