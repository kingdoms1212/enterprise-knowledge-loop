// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 표 정보로 기본 SQL을 서버 시작 때 만듦
package com.ekl.framework.dao;

import java.util.Objects;

/**
 * One database table and the record its rows map to, as a DAO declares it:
 * {@code Table.of("intake.documents", DocumentRow.class).secured()}. Record components map to columns by name
 * (camelCase to snake_case, or {@link Column}). The column list itself is read from {@code information_schema} when
 * the server starts ({@link TableCatalog}); a component without a column stops the start.
 *
 * <p>{@code secured()}: rows are permission-controlled resources, every read carries the permission condition.
 * {@code open()}: organization data without a resource policy (job runs, settings), reads are limited to the
 * organization only.
 */
public final class Table<T extends Record> {
    public enum Access { SECURED, OPEN, APPEND_ONLY }

    private final String schema;
    private final String name;
    private final Class<T> type;
    private final Access access;
    private final String idColumn;
    private final String resourceColumn;
    private final String organizationColumn;
    private final String versionColumn;
    private final String liveWhenNull;

    private Table(String schema, String name, Class<T> type, Access access, String idColumn, String resourceColumn,
                  String organizationColumn, String versionColumn, String liveWhenNull) {
        this.schema = schema;
        this.name = name;
        this.type = type;
        this.access = access;
        this.idColumn = idColumn;
        this.resourceColumn = resourceColumn;
        this.organizationColumn = organizationColumn;
        this.versionColumn = versionColumn;
        this.liveWhenNull = liveWhenNull;
    }

    /** {@code qualifiedName} is {@code schema.table}. Choose {@link #secured()} or {@link #open()} next. */
    public static <T extends Record> Table<T> of(String qualifiedName, Class<T> type) {
        var dot = qualifiedName.indexOf('.');
        if (dot < 1 || dot != qualifiedName.lastIndexOf('.') || !Identifiers.valid(qualifiedName.substring(0, dot))
                || !Identifiers.valid(qualifiedName.substring(dot + 1))) {
            throw new IllegalArgumentException("schema.table expected: " + qualifiedName);
        }
        return new Table<>(qualifiedName.substring(0, dot), qualifiedName.substring(dot + 1),
                Objects.requireNonNull(type), null, "id", "id", "organization_id", "row_version", null);
    }

    /** Rows are secured resources; the resource policy is keyed by the id column. */
    public Table<T> secured() {
        return secured(idColumn);
    }

    /** Rows are secured resources; the resource policy is keyed by {@code resourceColumn}. */
    public Table<T> secured(String resourceColumn) {
        return with(Access.SECURED, idColumn, Identifiers.require(resourceColumn), organizationColumn, versionColumn,
                liveWhenNull);
    }

    /** Organization data without a resource policy. */
    public Table<T> open() {
        return with(Access.OPEN, idColumn, null, organizationColumn, versionColumn, liveWhenNull);
    }

    /** Audit, history, state transition and approval records: insert and read only. */
    public Table<T> appendOnly() {
        return with(Access.APPEND_ONLY, idColumn, null, organizationColumn, versionColumn, liveWhenNull);
    }

    /** The key column; {@code null} for tables keyed by several columns (no lock, update or delete by id). */
    public Table<T> id(String column) {
        return with(access, column == null ? null : Identifiers.require(column), resourceColumn, organizationColumn,
                versionColumn, liveWhenNull);
    }

    /**
     * The organization column. {@code null}: the table has none. A secured table then takes the organization from
     * the resource ledger; an open table is a system table (outbox, idempotency keys) whose rows the caller already
     * narrowed by key, and it has no delete by organization.
     */
    public Table<T> organization(String column) {
        return with(access, idColumn, resourceColumn, column == null ? null : Identifiers.require(column), versionColumn,
                liveWhenNull);
    }

    public Table<T> version(String column) {
        return with(access, idColumn, resourceColumn, organizationColumn,
                column == null ? null : Identifiers.require(column), liveWhenNull);
    }

    /** Rows whose {@code column} is set (disposed, archived) are not read by the base queries. */
    public Table<T> liveWhenNull(String column) {
        return with(access, idColumn, resourceColumn, organizationColumn, versionColumn, Identifiers.require(column));
    }

    private Table<T> with(Access access, String id, String resource, String organization, String version, String live) {
        return new Table<>(schema, name, type, access, id, resource, organization, version, live);
    }

    public String qualifiedName() {
        return schema + "." + name;
    }

    public String schema() {
        return schema;
    }

    public String name() {
        return name;
    }

    public Class<T> type() {
        return type;
    }

    public Access access() {
        if (access == null) throw new IllegalStateException(qualifiedName() + ": choose secured(), open() or appendOnly()");
        return access;
    }

    public String idColumn() {
        return idColumn;
    }

    public String resourceColumn() {
        return resourceColumn;
    }

    public String organizationColumn() {
        return organizationColumn;
    }

    public String versionColumn() {
        return versionColumn;
    }

    public String liveWhenNullColumn() {
        return liveWhenNull;
    }

    @Override
    public String toString() {
        return qualifiedName() + " (" + access + ", " + type.getSimpleName() + ")";
    }
}
