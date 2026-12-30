// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 검색 조건 객체(칸·조건·정렬·쪽)
package com.ekl.framework.dao;

import java.util.Objects;

public record QueryOrder(QueryColumn column, boolean descending) {
    public QueryOrder {
        Objects.requireNonNull(column);
    }

    public static QueryOrder asc(String column) {
        return new QueryOrder(QueryColumn.of(column), false);
    }

    public static QueryOrder desc(String column) {
        return new QueryOrder(QueryColumn.of(column), true);
    }
}
