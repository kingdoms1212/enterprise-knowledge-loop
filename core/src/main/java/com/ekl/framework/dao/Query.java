// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 검색 조건 객체(칸·조건·정렬·쪽)
package com.ekl.framework.dao;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A list query on one table, built from objects only: the columns to read (empty means every column of the record),
 * conditions joined with AND, order and page. BaseDao turns it into SQL with bound values and always appends the
 * organization and permission conditions last.
 */
public record Query<T extends Record>(List<QueryColumn> select, List<SearchCondition> where, List<QueryOrder> order,
                                      QueryPage page) {
    public Query {
        select = List.copyOf(select);
        where = List.copyOf(where);
        order = List.copyOf(order);
        Objects.requireNonNull(page);
    }

    public static <T extends Record> Query<T> all() {
        return new Query<>(List.of(), List.of(), List.of(), QueryPage.first(QueryPage.MAX_SIZE));
    }

    public Query<T> select(String... columns) {
        var next = new ArrayList<>(select);
        for (var column : columns) next.add(QueryColumn.of(column));
        return new Query<>(next, where, order, page);
    }

    public Query<T> where(SearchCondition condition) {
        var next = new ArrayList<>(where);
        next.add(condition);
        return new Query<>(select, next, order, page);
    }

    public Query<T> orderBy(QueryOrder... orders) {
        var next = new ArrayList<>(order);
        next.addAll(List.of(orders));
        return new Query<>(select, where, next, page);
    }

    public Query<T> page(QueryPage page) {
        return new Query<>(select, where, order, page);
    }

    /** True when no columns were chosen: every column of the record is read. */
    public boolean isEmpty() {
        return select.isEmpty();
    }
}
