// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: insert·update 값(항상 바인딩)
// [S093] 2026-12-31 jsonb 값, 명시적 null, 1 더하기, 조건의 null 검사
package com.ekl.framework.dao;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Column values for insert and update, in order. Values are bound; {@link #now(String)} writes {@code now()}. */
public final class Values {
    static final Object NOW = new Object() {
        @Override
        public String toString() {
            return "now()";
        }
    };
    /** Writes SQL null even in an insert (where a plain null value leaves the column to its default). */
    static final Object NULL = marker("null");
    /** {@code column = column + 1}. */
    static final Object INCREMENT = marker("+1");
    /** In a condition: {@code column is null}. */
    static final Object IS_NULL = marker("is null");
    /** In a condition: {@code column is not null}. */
    static final Object NOT_NULL = marker("is not null");

    /** A jsonb value given as JSON text, written as {@code cast(:value as jsonb)}. */
    record Json(String text) {
    }

    private static Object marker(String text) {
        return new Object() {
            @Override
            public String toString() {
                return text;
            }
        };
    }

    private final Map<String, Object> values;

    private Values(Map<String, Object> values) {
        this.values = values;
    }

    public static Values of() {
        return new Values(new LinkedHashMap<>());
    }

    public static Values of(String column, Object value) {
        return of().and(column, value);
    }

    public Values and(String column, Object value) {
        if (values.containsKey(Identifiers.require(column))) throw new IllegalArgumentException("column twice: " + column);
        var next = new LinkedHashMap<>(values);
        next.put(column, value);
        return new Values(next);
    }

    /** The column takes the transaction time ({@code now()}). */
    public Values now(String column) {
        return and(column, NOW);
    }

    /** Like {@link #and}, but a null value is written as SQL null (an insert does not leave it to the default). */
    public Values orNull(String column, Object value) {
        return and(column, value == null ? NULL : value);
    }

    /** A jsonb column from JSON text (null text: SQL null). */
    public Values json(String column, String json) {
        return and(column, json == null ? NULL : new Json(json));
    }

    /** {@code column = column + 1} in an update. */
    public Values increment(String column) {
        return and(column, INCREMENT);
    }

    /** In a condition: {@code column is null}. */
    public Values isNull(String column) {
        return and(column, IS_NULL);
    }

    /** In a condition: {@code column is not null}. */
    public Values notNull(String column) {
        return and(column, NOT_NULL);
    }

    public Map<String, Object> asMap() {
        return Collections.unmodifiableMap(values);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }
}
