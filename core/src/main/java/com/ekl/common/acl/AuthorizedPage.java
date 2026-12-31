// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S090] 2026-12-30 목록 한 쪽을 권한 조건 SQL 한 번으로(filtered)
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.common.acl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.page.PageCursor;
import com.ekl.framework.session.SessionContext;

public final class AuthorizedPage {
    /** One page of rows the READ filter allows, by id after {@code after}. */
    @FunctionalInterface
    public interface FilteredQuery<T> {
        List<T> page(ReadFilter read, UUID after, int limit);
    }

    /**
     * A list page by one SQL: the user's READ rights as a filter in the statement (no per-row check and read).
     * One row more than the page tells whether a next page exists; the cursor is the last row's id.
     */
    public static <T> CursorPage<T> filtered(SessionContext session, String cursor, int limit,
                                            AuthorizationBlo authorization, FilteredQuery<T> query,
                                            Function<T, UUID> idOf) {
        PageCursor.limit(limit);
        UUID after = PageCursor.id(cursor);
        if (!authorization.hasRole(session, "READ", null)) {
            return CursorPage.empty();
        }
        var rows = query.page(authorization.readFilter(session), after, limit + 1);
        return CursorPage.of(rows, limit, row -> row, row -> idOf.apply(row).toString());
    }

    private static final int BATCH_SIZE = 64;

    private AuthorizedPage() {
    }

    /**
     * A list page whose rows need more than the READ filter (for example readable sources or an open approval step):
     * READ is decided per batch, the rest per row in {@code load}.
     */
    public static <T> CursorPage<T> read(SessionContext session, String resourceType, String cursor, int limit,
                                        AuthorizationBlo authorization,
                                        BiFunction<UUID, Integer, List<UUID>> candidates,
                                        Function<ResourceReadScope, Optional<T>> load) {
        return read(session, resourceType, cursor, limit, authorization::hasRole, authorization::readableScopes,
                candidates, load);
    }

    private interface Roles {
        boolean hasRole(SessionContext session, String action, UUID department);
    }

    private interface Scopes {
        java.util.Map<UUID, ResourceReadScope> readable(SessionContext session, List<UUID> ids, String type);
    }

    private static <T> CursorPage<T> read(SessionContext session, String resourceType, String cursor, int limit,
                                         Roles roles, Scopes readable,
                                         BiFunction<UUID, Integer, List<UUID>> candidates,
                                         Function<ResourceReadScope, Optional<T>> load) {
        PageCursor.limit(limit);
        UUID after = PageCursor.id(cursor);
        if (!roles.hasRole(session, "READ", null)) {
            return CursorPage.empty();
        }
        var items = new ArrayList<T>();
        UUID lastVisible = null;
        while (true) {
            var batch = candidates.apply(after, BATCH_SIZE);
            var scopes = readable.readable(session, batch, resourceType);
            for (var id : batch) {
                var scope = scopes.get(id);
                if (scope == null) {
                    continue;
                }
                var row = load.apply(scope);
                if (row.isPresent()) {
                    if (items.size() == limit) {
                        return new CursorPage<>(items, lastVisible.toString());
                    }
                    items.add(row.orElseThrow());
                    lastVisible = id;
                }
            }
            if (batch.size() < BATCH_SIZE) {
                return new CursorPage<>(items, null);
            }
            after = batch.getLast();
        }
    }

}
