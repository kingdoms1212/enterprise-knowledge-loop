// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 검색 조건 객체(칸·조건·정렬·쪽)
// [S091] 2026-12-30 표 소유: null 아님, 데이터베이스 시각 이후(유효 기간) 조건
package com.ekl.framework.dao;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** One comparison of a column with bound values. Values never become SQL text. */
public record SearchCondition(QueryColumn column, Operator operator, List<Object> values) {
    public enum Operator {
        /** {@code column = value} */
        EQUALS,
        /** {@code column in (values)}; an empty list matches nothing */
        IN,
        /** {@code column between low and high} */
        BETWEEN,
        /** {@code column like 'value%'}: the value is a prefix, its % and _ are matched literally */
        STARTS_WITH,
        /** {@code column is null} */
        IS_NULL,
        /** {@code column is not null} */
        NOT_NULL,
        /** {@code column > now()}: still valid at the transaction time (expiry, lease, lock) */
        AFTER_NOW
    }

    public SearchCondition {
        Objects.requireNonNull(column);
        Objects.requireNonNull(operator);
        values = values == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(values));
        int expected = switch (operator) {
            case EQUALS, STARTS_WITH -> 1;
            case BETWEEN -> 2;
            case IS_NULL, NOT_NULL, AFTER_NOW -> 0;
            case IN -> -1;
        };
        if (expected >= 0 && values.size() != expected) {
            throw new IllegalArgumentException(operator + " takes " + expected + " value(s)");
        }
        if (operator != Operator.IN && values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException(operator + ": use IS_NULL for null");
        }
    }

    public static SearchCondition equalTo(String column, Object value) {
        return new SearchCondition(QueryColumn.of(column), Operator.EQUALS, List.of(value));
    }

    public static SearchCondition in(String column, Collection<?> values) {
        return new SearchCondition(QueryColumn.of(column), Operator.IN, List.copyOf(values));
    }

    public static SearchCondition between(String column, Object low, Object high) {
        return new SearchCondition(QueryColumn.of(column), Operator.BETWEEN, List.of(low, high));
    }

    public static SearchCondition startsWith(String column, String prefix) {
        return new SearchCondition(QueryColumn.of(column), Operator.STARTS_WITH, List.of(prefix));
    }

    public static SearchCondition isNull(String column) {
        return new SearchCondition(QueryColumn.of(column), Operator.IS_NULL, List.of());
    }

    public static SearchCondition notNull(String column) {
        return new SearchCondition(QueryColumn.of(column), Operator.NOT_NULL, List.of());
    }

    public static SearchCondition afterNow(String column) {
        return new SearchCondition(QueryColumn.of(column), Operator.AFTER_NOW, List.of());
    }
}
