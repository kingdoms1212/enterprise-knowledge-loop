// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S094] 2026-12-31 페이지 객체를 framework로: 목록 응답 한 쪽(items, nextCursor), 영역마다 따로 두던 페이지 record를 하나로
// [S095] 2026-12-31 map: 쪽 안의 행을 응답 DTO로 바꿈
package com.ekl.framework.page;

import java.util.List;
import java.util.function.Function;

/**
 * One page of a cursor-paged list, as every list API answers it: {@code {"items": [...], "nextCursor": "..."}}.
 * {@code nextCursor} is null on the last page. The only page type outside the framework (see LayerRulesTest).
 */
public record CursorPage<T>(List<T> items, String nextCursor) {
    public CursorPage {
        items = List.copyOf(items);
    }

    /** The same page with each item converted (for example a model row to its response DTO). */
    public <R> CursorPage<R> map(Function<? super T, ? extends R> convert) {
        return new CursorPage<>(items.stream().<R>map(convert).toList(), nextCursor);
    }

    public static <T> CursorPage<T> empty() {
        return new CursorPage<>(List.of(), null);
    }

    /**
     * A page from {@code limit + 1} fetched rows: the extra row only tells that a next page exists, and the cursor is
     * the last shown row's.
     */
    public static <R, T> CursorPage<T> of(List<R> rows, int limit, Function<R, T> item, Function<R, String> cursorOf) {
        var shown = rows.subList(0, Math.min(limit, rows.size()));
        return new CursorPage<>(shown.stream().map(item).toList(),
                rows.size() > limit ? cursorOf.apply(shown.getLast()) : null);
    }
}
