// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S107] 2027-01-01 기본 조회 템플릿 인터페이스(Spring Data Repository처럼 조회만)
package com.ekl.framework.blo;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.Query;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.session.SessionContext;

/** The base reads of a BLO over one table (implemented by {@link BaseBloImpl}). */
public interface BaseBlo<T extends Record> {
    /** The row when the session may read it (empty when refused or missing). */
    Optional<T> get(SessionContext session, UUID id);

    /** A page of the rows the session may read, filtered and ordered by {@code query}. */
    CursorPage<T> list(SessionContext session, Query<T> query, String cursor, int limit);
}
