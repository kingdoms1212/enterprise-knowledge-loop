// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 업무 예외 타입으로 확인
package com.ekl.framework.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import com.ekl.framework.exception.UnprocessableException;

class PageCursorTest {
    @Test
    void limitIsOneToHundred() {
        assertThat(PageCursor.limit(1)).isEqualTo(1);
        assertThat(PageCursor.limit(100)).isEqualTo(100);
        assertThatThrownBy(() -> PageCursor.limit(0)).isInstanceOf(UnprocessableException.class)
                .hasMessageContaining("422");
        assertThatThrownBy(() -> PageCursor.limit(101)).isInstanceOf(UnprocessableException.class);
    }

    @Test
    void idCursor() {
        var id = UUID.randomUUID();
        assertThat(PageCursor.id(null)).isNull();
        assertThat(PageCursor.id(id.toString())).isEqualTo(id);
        assertThatThrownBy(() -> PageCursor.id("x")).isInstanceOf(UnprocessableException.class);
    }

    @Test
    void encodedCursorRoundTripsAndKeepsTheEarlierFormat() {
        var time = OffsetDateTime.parse("2026-12-31T08:00:00+09:00");
        var id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var cursor = PageCursor.encode(time, id);
        // The library's earlier cursor: Base64url without padding of "time|id".
        assertThat(cursor).isEqualTo(java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString((time + "|" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(PageCursor.decode(cursor, 2)).containsExactly(time.toString(), id.toString());
        assertThat(PageCursor.decode(null, 2)).isNull();
        assertThatThrownBy(() -> PageCursor.decode(cursor, 3)).isInstanceOf(UnprocessableException.class);
        assertThatThrownBy(() -> PageCursor.decode("***", 2)).isInstanceOf(UnprocessableException.class);
        assertThatThrownBy(() -> PageCursor.decode("a".repeat(129), 2)).isInstanceOf(UnprocessableException.class);
    }

    @Test
    void pageFromOneRowMore() {
        var last = CursorPage.of(List.of(1, 2), 2, i -> "r" + i, i -> "c" + i);
        assertThat(last.items()).containsExactly("r1", "r2");
        assertThat(last.nextCursor()).isNull();
        var more = CursorPage.of(List.of(1, 2, 3), 2, i -> "r" + i, i -> "c" + i);
        assertThat(more.items()).containsExactly("r1", "r2");
        assertThat(more.nextCursor()).isEqualTo("c2");
        assertThat(CursorPage.empty().items()).isEmpty();
    }
}
