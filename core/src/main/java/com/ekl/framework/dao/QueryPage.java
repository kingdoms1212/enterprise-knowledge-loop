// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 검색 조건 객체(칸·조건·정렬·쪽)
package com.ekl.framework.dao;

/** Offset paging. At most {@link #MAX_SIZE} rows per page. */
public record QueryPage(int offset, int size) {
    public static final int MAX_SIZE = 200;

    public QueryPage {
        if (offset < 0 || size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("page offset >= 0 and size 1.." + MAX_SIZE);
        }
    }

    public static QueryPage first(int size) {
        return new QueryPage(0, size);
    }
}
