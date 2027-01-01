// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 조회 템플릿 구현: 세션을 꺼내 BLO에 맡김(한 번만 작성, 업무 Service 구현에는 기본 조회 코드 없음)
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.framework.service;

import java.util.Optional;
import java.util.UUID;


import com.ekl.framework.blo.BaseBlo;
import com.ekl.framework.dao.Query;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;

/**
 * The read template of an object's Service: takes the session out at the entrance and hands it to the BLO. A
 * business Service extends it and keeps only its own methods.
 */
public abstract class BaseServiceImpl<T extends Record, B extends BaseBlo<T>> implements BaseService<T> {
    private final CurrentSession sessions;
    protected final B blo;

    protected BaseServiceImpl(CurrentSession sessions, B blo) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    public Optional<T> get(RequestActor actor, UUID id) {
        return blo.get(session(actor), id);
    }

    @Override
    public CursorPage<T> list(RequestActor actor, Query<T> query, String cursor, int limit) {
        return blo.list(session(actor), query, cursor, limit);
    }

    /** The request's session context (401 or 409 when it is no longer valid). */
    protected SessionContext session(RequestActor actor) {
        return sessions.current(actor);
    }

    protected CurrentSession sessions() {
        return sessions;
    }
}
