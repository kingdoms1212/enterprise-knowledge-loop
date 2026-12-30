// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 검색 조건 객체(칸·조건·정렬·쪽)
package com.ekl.framework.dao;

/** A column of the DAO's table, by name. BaseDao refuses names that are not in the table's column list. */
public record QueryColumn(String name) {
    public QueryColumn {
        Identifiers.require(name);
    }

    public static QueryColumn of(String name) {
        return new QueryColumn(name);
    }
}
