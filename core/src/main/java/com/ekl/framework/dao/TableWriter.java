// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S093] 2026-12-31 Base 구조: 소유 표(주 표·딸린 표)의 기본 쓰기(넣기·충돌 시 무시·upsert·조건 수정·조건 삭제)
// [S096] 2026-12-31 조건이 맞을 때만 넣기(insert-select ... where 조건): 확인과 넣기를 한 문장으로
package com.ekl.framework.dao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Basic writes of one table the DAO owns: the main table of a BaseDao or one of the child tables it declares with
 * {@link Table#owns(String...)}. Every column is checked against the column list read at start; values are always
 * bound ({@link Values}). What these cannot say (insert-select from other tables, update ... from, case, computed values) stays hand
 * SQL in the owner DAO, marked {@code // [고유 SQL] <reason>} (checked by the architecture test).
 */
public final class TableWriter {
    private final JdbcClient jdbc;
    private final String table;
    private final Supplier<Set<String>> columns;

    TableWriter(JdbcClient jdbc, String table, Supplier<Set<String>> columns) {
        this.jdbc = jdbc;
        this.table = Identifiers.requireQualified(table);
        this.columns = columns;
    }

    public String table() {
        return table;
    }

    /** {@code insert into table (columns) values (...)}; a null {@link Values#and} value is left to the default. */
    public int insert(Values values) {
        var statement = insertStatement(values, "");
        return jdbc.sql(statement.sql()).params(statement.parameters()).update();
    }

    /** Like {@link #insert}, returning {@code column} of the new row. */
    public <R> R insertReturning(Values values, String column, Class<R> type) {
        var statement = insertStatement(values, " returning " + column(column));
        return jdbc.sql(statement.sql()).params(statement.parameters()).query(type).single();
    }

    /**
     * {@code insert ... on conflict (conflict) do nothing}: 0 when the row is already there. With no columns, any
     * unique constraint counts ({@code on conflict do nothing}).
     */
    public int insertOrIgnore(Values values, String... conflict) {
        var statement = ignoreStatement(values, conflict);
        return jdbc.sql(statement.sql()).params(statement.parameters()).update();
    }

    /**
     * {@code insert into table (columns) select <values> where <condition> on conflict (conflict) do nothing}: the
     * check and the write are one statement, so nothing can change between them. The condition is the caller's SQL
     * (an {@code exists (...)} over another table, say); its parameters are named {@code c_*} so they never meet a
     * column parameter. 0 when the condition is false or the row is already there.
     */
    public int insertOrIgnoreIf(Values values, String condition, Map<String, ?> conditionParameters,
                                String... conflict) {
        var statement = ignoreIfStatement(values, condition, conditionParameters, conflict);
        return jdbc.sql(statement.sql()).params(statement.parameters()).update();
    }

    /**
     * {@code insert ... on conflict (conflict) do update set <c> = excluded.<c>, ...}: the listed columns take the new
     * row's values, the others keep the stored ones.
     */
    public int upsert(Values values, List<String> conflict, String... replace) {
        var statement = upsertStatement(values, conflict, replace);
        return jdbc.sql(statement.sql()).params(statement.parameters()).update();
    }

    /** {@code update table set <set> where <where>} (each where value is {@code column = value}). */
    public int update(Values set, Values where) {
        var statement = updateStatement(set, where);
        return jdbc.sql(statement.sql()).params(statement.parameters()).update();
    }

    /** {@code delete from table where <where>}. */
    public int delete(Values where) {
        var statement = deleteStatement(where);
        return jdbc.sql(statement.sql()).params(statement.parameters()).update();
    }

    TableAccess.Statement updateStatement(Values set, Values where) {
        if (set.isEmpty()) throw new IllegalArgumentException("nothing to update");
        if (where.isEmpty()) throw new IllegalArgumentException(table + ": an update needs a condition");
        var parameters = new HashMap<String, Object>();
        var assignments = new ArrayList<String>();
        set.asMap().forEach((column, value) -> assignments.add(column(column) + " = " + expression(column, value,
                "s_" + column, parameters)));
        return new TableAccess.Statement("update " + table + " set " + String.join(", ", assignments) + " where "
                + where(where, parameters), parameters);
    }

    TableAccess.Statement deleteStatement(Values where) {
        if (where.isEmpty()) throw new IllegalArgumentException(table + ": a delete needs a condition");
        var parameters = new HashMap<String, Object>();
        return new TableAccess.Statement("delete from " + table + " where " + where(where, parameters), parameters);
    }

    private String where(Values where, Map<String, Object> parameters) {
        var conditions = new ArrayList<String>();
        where.asMap().forEach((column, value) -> {
            if (value == Values.IS_NULL) {
                conditions.add(column(column) + " is null");
            } else if (value == Values.NOT_NULL) {
                conditions.add(column(column) + " is not null");
            } else {
                conditions.add(column(column) + " = " + expression(column, value, "w_" + column, parameters));
            }
        });
        return String.join(" and ", conditions);
    }

    TableAccess.Statement ignoreStatement(Values values, String... conflict) {
        var target = conflict.length == 0 ? "" : " (" + columnList(List.of(conflict)) + ")";
        return insertStatement(values, " on conflict" + target + " do nothing");
    }

    TableAccess.Statement ignoreIfStatement(Values values, String condition, Map<String, ?> conditionParameters,
                                            String... conflict) {
        if (condition == null || condition.isBlank()) throw new IllegalArgumentException("no condition: use insertOrIgnore");
        var target = conflict.length == 0 ? "" : " (" + columnList(List.of(conflict)) + ")";
        var statement = insertStatement(values, " where " + condition + " on conflict" + target + " do nothing", true);
        var parameters = new HashMap<>(statement.parameters());
        conditionParameters.forEach((name, value) -> {
            if (!name.startsWith("c_")) throw new IllegalArgumentException(name + ": condition parameters are named c_*");
            parameters.put(name, value);
        });
        return new TableAccess.Statement(statement.sql(), parameters);
    }

    TableAccess.Statement upsertStatement(Values values, List<String> conflict, String... replace) {
        if (replace.length == 0) throw new IllegalArgumentException("nothing to replace: use insertOrIgnore");
        var set = new ArrayList<String>();
        for (var column : replace) set.add(column(column) + " = excluded." + column);
        return insertStatement(values, " on conflict (" + columnList(conflict) + ") do update set "
                + String.join(", ", set));
    }

    TableAccess.Statement insertStatement(Values values, String tail) {
        return insertStatement(values, tail, false);
    }

    private TableAccess.Statement insertStatement(Values values, String tail, boolean select) {
        if (values.isEmpty()) throw new IllegalArgumentException("nothing to insert");
        var names = new ArrayList<String>();
        var placeholders = new ArrayList<String>();
        var parameters = new HashMap<String, Object>();
        values.asMap().forEach((column, value) -> {
            column(column);
            if (value == null) return;
            names.add(column);
            placeholders.add(expression(column, value, column, parameters));
        });
        var source = select ? " select " + String.join(", ", placeholders)
                : " values (" + String.join(", ", placeholders) + ")";
        return new TableAccess.Statement("insert into " + table + " (" + String.join(", ", names) + ")" + source + tail,
                parameters);
    }

    static String expression(String column, Object value, String name, Map<String, Object> parameters) {
        if (value == Values.NOW) return "now()";
        if (value == Values.INCREMENT) return column + " + 1";
        if (value == Values.IS_NULL || value == Values.NOT_NULL) {
            throw new IllegalArgumentException(column + ": a null test is a condition, not a value");
        }
        if (value instanceof Values.Json json) {
            parameters.put(name, json.text());
            return "cast(:" + name + " as jsonb)";
        }
        parameters.put(name, value == Values.NULL ? null : value);
        return ":" + name;
    }

    private String column(String column) {
        Identifiers.require(column);
        if (!columns.get().contains(column)) throw new IllegalArgumentException(table + " has no column " + column);
        return column;
    }

    private String columnList(List<String> names) {
        if (names.isEmpty()) throw new IllegalArgumentException("no conflict columns");
        var checked = new ArrayList<String>();
        for (var name : names) checked.add(column(name));
        return String.join(", ", checked);
    }
}
