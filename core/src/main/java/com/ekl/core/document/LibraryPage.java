// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.core.document;

import java.util.List;

public record LibraryPage<T>(List<T> items, String nextCursor) {
    public LibraryPage {
        items = List.copyOf(items);
    }
}
