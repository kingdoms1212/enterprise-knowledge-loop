// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: SQL 조건 조각과 바인딩 값
package com.ekl.framework.dao;

import java.util.Map;
import java.util.Objects;

/** A SQL condition with named parameters, to be ANDed into a statement. */
public record Condition(String sql, Map<String, ?> parameters) {
    public Condition {
        // Parenthesized and padded, so it can be appended after any text, even a text block's trailing "and".
        sql = " (" + Objects.requireNonNull(sql).strip() + ") ";
        parameters = Map.copyOf(parameters);
    }

    /** {@code select ... where <other> and <this>}. */
    public String and(String other) {
        return "(" + other + ") and" + sql;
    }
}
