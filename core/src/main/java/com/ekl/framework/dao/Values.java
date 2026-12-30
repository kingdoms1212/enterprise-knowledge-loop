// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: insert·update 값(항상 바인딩)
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

    public Map<String, Object> asMap() {
        return Collections.unmodifiableMap(values);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }
}
