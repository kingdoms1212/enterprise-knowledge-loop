// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S107] 2027-01-01 기본 조회 템플릿 인터페이스(Spring Data Repository처럼 조회만). 객체별 Service 인터페이스가 이어받음
package com.ekl.framework.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.Query;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.session.RequestActor;

/** The base reads of an object's Service (implemented by {@link BaseServiceImpl}). */
public interface BaseService<T extends Record> {
    Optional<T> get(RequestActor actor, UUID id);

    CursorPage<T> list(RequestActor actor, Query<T> query, String cursor, int limit);
}
