// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: BaseDao·AppendOnlyDao의 공통 부분(표 정보, 칸 목록, 기본 SQL, record 변환)
// [S093] 2026-12-31 주 표·딸린 표의 기본 쓰기는 TableWriter로(insert 문도 같은 것을 씀)
// [S096] 2026-12-31 조건이 맞을 때만 넣기(insertOrIgnoreIf)
package com.ekl.framework.dao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * What BaseDao and AppendOnlyDao share: the table, its column list (read at start by {@link TableCatalog}), the
 * prepared base SQL and the record mapping. Methods are not final: Spring may proxy repositories by subclass.
 */
public abstract class TableAccess<T extends Record> {
    /** The resource ledger: the organization of a secured resource whose own table has no organization column. */
    static final String LEDGER = "iam.secured_resources";
    private static final Logger LOG = LogManager.getLogger(TableAccess.class);

    private final JdbcClient jdbc;
    private final Table<T> table;
    private final RecordMapper<T> mapper;
    private volatile Set<String> tableColumns;
    private volatile String selectList;
    private volatile String organizationCondition;
    private volatile Map<String, Set<String>> ownedColumns = Map.of();

    protected TableAccess(JdbcClient jdbc, Table<T> table) {
        this.jdbc = jdbc;
        this.table = table;
        this.mapper = new RecordMapper<>(table.type());
        table.access();
    }

    protected JdbcClient jdbc() {
        return jdbc;
    }

    public Table<T> table() {
        return table;
    }

    /** Maps a row of any statement to the record by column label. */
    protected RowMapper<T> rowMapper() {
        return mapper;
    }

    RecordMapper<T> recordMapper() {
        return mapper;
    }

    /** The shape of a list statement, for the start log. */
    String searchShape() {
        var live = liveCondition() == null ? "" : liveCondition() + " and ";
        return "select " + selectList() + " from " + from() + " where <conditions> and " + live
                + (organizationCondition() == null ? "true" : organizationCondition())
                + (table().access() == Table.Access.SECURED ? " and <permission(t." + table().resourceColumn() + ")>" : "")
                + " order by <order> limit <size <= " + QueryPage.MAX_SIZE + "> offset <offset>";
    }

    /** Called once by TableCatalog with the columns of every table this DAO owns (main table included). */
    void prepareOwned(Map<String, Set<String>> columns) {
        var owned = new HashMap<String, Set<String>>();
        for (var name : table.ownedTables()) owned.put(name, Set.copyOf(columns.getOrDefault(name, Set.of())));
        this.ownedColumns = Map.copyOf(owned);
    }

    /** Basic writes of the main table. */
    protected TableWriter writer() {
        return new TableWriter(jdbc, table.qualifiedName(), this::columns);
    }

    /** Basic writes of a child table this DAO declared with {@link Table#owns(String...)}. */
    protected TableWriter owned(String name) {
        if (!table.ownedTables().contains(name)) {
            throw new IllegalArgumentException(name + " is not owned by " + getClass().getName());
        }
        return new TableWriter(jdbc, name, () -> {
            var columns = ownedColumns.get(name);
            if (columns == null || columns.isEmpty()) {
                throw new IllegalStateException(name + ": not prepared yet (server still starting)");
            }
            return columns;
        });
    }

    /** {@code insert ... on conflict (conflict) do nothing} on the main table. */
    protected int insertOrIgnore(Values values, String... conflict) {
        return writer().insertOrIgnore(values, conflict);
    }

    /** {@code insert ... select ... where <condition> on conflict (conflict) do nothing} on the main table. */
    protected int insertOrIgnoreIf(Values values, String condition, Map<String, ?> conditionParameters,
                                   String... conflict) {
        return writer().insertOrIgnoreIf(values, condition, conditionParameters, conflict);
    }

    /** {@code insert ... on conflict (conflict) do update set <replace> = excluded.<replace>} on the main table. */
    protected int upsert(Values values, List<String> conflict, String... replace) {
        return writer().upsert(values, conflict, replace);
    }

    /** {@code update main table set <set> where <where>} without a version check (see BaseDao.updateVersioned). */
    protected int updateWhere(Values set, Values where) {
        return writer().update(set, where);
    }

    /** {@code delete from main table where <where>}. */
    protected int deleteWhere(Values where) {
        return writer().delete(where);
    }

    /** Called once by TableCatalog with the columns information_schema lists for the table. */
    void prepare(Set<String> columns) {
        if (columns.isEmpty()) {
            throw new IllegalStateException(table.qualifiedName() + ": table not found (" + getClass().getName() + ")");
        }
        var missing = mapper.columns().stream().filter(column -> !columns.contains(column)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException(table.type().getName() + " does not match " + table.qualifiedName()
                    + ": no column " + missing);
        }
        for (var required : requiredColumns()) {
            if (required != null && !columns.contains(required)) {
                throw new IllegalStateException(table.qualifiedName() + ": no column " + required + " ("
                        + getClass().getName() + ")");
            }
        }
        this.tableColumns = Set.copyOf(columns);
        this.selectList = mapper.columns().stream().map(column -> "t." + column).collect(Collectors.joining(", "));
        if (table.organizationColumn() != null && columns.contains(table.organizationColumn())) {
            this.organizationCondition = "t." + table.organizationColumn() + " = :__org";
        } else if (table.access() == Table.Access.SECURED) {
            this.organizationCondition = "exists (select 1 from " + LEDGER + " __r where __r.id = t."
                    + table.resourceColumn() + " and __r.organization_id = :__org)";
        } else if (table.organizationColumn() == null) {
            this.organizationCondition = null;
        } else {
            throw new IllegalStateException(table.qualifiedName() + ": no column " + table.organizationColumn()
                    + " (declare organization(null) for a system table)");
        }
        prepared();
        LOG.debug("{} {}: {}", getClass().getSimpleName(), table, baseStatements());
    }

    /** Columns the base statements of this kind of DAO need besides the record's. */
    List<String> requiredColumns() {
        var required = new ArrayList<String>();
        required.add(table.idColumn());
        if (table.access() == Table.Access.SECURED) required.add(table.resourceColumn());
        required.add(table.liveWhenNullColumn());
        return required;
    }

    /** Hook for subclasses to build their own statements once the columns are known. */
    void prepared() {
    }

    /** The statements this DAO prepared, for the start log. */
    abstract Map<String, String> baseStatements();

    boolean ready() {
        return tableColumns != null;
    }

    Set<String> columns() {
        if (tableColumns == null) {
            throw new IllegalStateException(table.qualifiedName() + ": not prepared yet (server still starting)");
        }
        return tableColumns;
    }

    String selectList() {
        columns();
        return selectList;
    }

    /** The organization condition on {@code t}, or null for a system table without organization. */
    String organizationCondition() {
        columns();
        return organizationCondition;
    }


    String from() {
        return table.qualifiedName() + " t";
    }

    String liveCondition() {
        return table.liveWhenNullColumn() == null ? null : "t." + table.liveWhenNullColumn() + " is null";
    }

    String column(QueryColumn column) {
        if (!columns().contains(column.name())) {
            throw new IllegalArgumentException(table.qualifiedName() + " has no column " + column.name());
        }
        return "t." + column.name();
    }

    /** Builds {@code select ... where ... order by ... limit} for a query; values become parameters. */
    Statement search(ReadAccess access, Query<T> query, boolean count) {
        var parameters = new HashMap<String, Object>();
        var where = new ArrayList<String>();
        int index = 0;
        for (var condition : query.where()) {
            var column = column(condition.column());
            var name = "__p" + index++;
            switch (condition.operator()) {
                case EQUALS -> {
                    where.add(column + " = :" + name);
                    parameters.put(name, condition.values().getFirst());
                }
                case IN -> {
                    if (condition.values().isEmpty()) {
                        where.add("false");
                    } else {
                        where.add(column + " in (:" + name + ")");
                        parameters.put(name, condition.values());
                    }
                }
                case BETWEEN -> {
                    where.add(column + " between :" + name + "a and :" + name + "b");
                    parameters.put(name + "a", condition.values().get(0));
                    parameters.put(name + "b", condition.values().get(1));
                }
                case STARTS_WITH -> {
                    where.add(column + " like :" + name + " escape '\\'");
                    parameters.put(name, escapeLike(condition.values().getFirst().toString()) + "%");
                }
                case IS_NULL -> where.add(column + " is null");
                case NOT_NULL -> where.add(column + " is not null");
                case AFTER_NOW -> where.add(column + " > now()");
            }
        }
        var live = liveCondition();
        if (live != null) where.add(live);
        // Organization and permission come last, always (ADR15).
        if (organizationCondition() != null) {
            if (access.organizationId() == null) {
                throw new IllegalArgumentException(table.qualifiedName() + " has an organization: name it");
            }
            where.add(organizationCondition());
            parameters.put("__org", access.organizationId());
        }
        var permission = permission(access);
        if (permission != null) {
            where.add(permission.sql());
            parameters.putAll(permission.parameters());
        }
        var sql = new StringBuilder("select ");
        if (count) {
            sql.append("count(*)");
        } else if (query.isEmpty()) {
            sql.append(selectList());
        } else {
            sql.append(query.select().stream().map(this::column).collect(Collectors.joining(", ")));
        }
        sql.append(" from ").append(from()).append(" where ").append(String.join(" and ", where));
        if (!count) {
            if (!query.order().isEmpty()) {
                sql.append(" order by ").append(query.order().stream()
                        .map(order -> column(order.column()) + (order.descending() ? " desc" : " asc"))
                        .collect(Collectors.joining(", ")));
            }
            sql.append(" limit ").append(query.page().size()).append(" offset ").append(query.page().offset());
        }
        return new Statement(sql.toString(), parameters);
    }

    /** The permission condition of a list read; secured tables refuse organization-only access. */
    Condition permission(ReadAccess access) {
        if (table.access() != Table.Access.SECURED) return null;
        var condition = access.condition("t." + table.resourceColumn());
        if (condition == null) {
            throw new IllegalArgumentException(table.qualifiedName() + " is secured: a permission filter is required");
        }
        return condition;
    }

    /** Like {@link #insertValues}, returning {@code column} of the new row ({@code returning column}). */
    protected <R> R insertReturning(Values values, String column, Class<R> type) {
        return writer().insertReturning(values, column, type);
    }

    /** {@code insert into table (columns) values (...)}; null values are left to the column default. */
    int insertValues(Values values) {
        return writer().insert(values);
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    static Map<String, Object> parameters(UUID organization, UUID id) {
        var parameters = new HashMap<String, Object>();
        parameters.put("__org", organization);
        parameters.put("__id", id);
        return parameters;
    }

    record Statement(String sql, Map<String, Object> parameters) {
    }
}
