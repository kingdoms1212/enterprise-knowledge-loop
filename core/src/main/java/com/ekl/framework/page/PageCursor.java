// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S094] 2026-12-31 페이지 객체를 framework로: 쪽 크기 검사와 커서 만들기·읽기(잘못되면 422)를 한곳에
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.page;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.UnprocessableException;


/**
 * The request side of a cursor page: page size and the opaque cursor. Every bad value answers 422, as the list APIs
 * did before. A cursor is either a row id, or several values joined and Base64url-encoded (at most 128 characters).
 */
public final class PageCursor {
    public static final int MAX_LIMIT = 100;
    static final int MAX_CURSOR_LENGTH = 128;

    private PageCursor() {
    }

    /** The page size, 1..{@value #MAX_LIMIT}. */
    public static int limit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) throw invalid();
        return limit;
    }

    /** A row-id cursor (null on the first page). */
    public static UUID id(String cursor) {
        try {
            return cursor == null ? null : UUID.fromString(cursor);
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
    }

    /** A cursor of several values (for example the sort time and the row id). */
    public static String encode(Object... parts) {
        var value = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) value.append('|');
            value.append(parts[i]);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The values of an {@link #encode} cursor, exactly {@code parts} of them (null on the first page). */
    public static String[] decode(String cursor, int parts) {
        if (cursor == null) return null;
        try {
            if (cursor.length() > MAX_CURSOR_LENGTH) throw invalid();
            var value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", -1);
            if (value.length != parts) throw invalid();
            return value;
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
    }

    public static BusinessException invalid() {
        return new UnprocessableException();
    }
}
