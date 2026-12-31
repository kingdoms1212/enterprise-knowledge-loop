// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S098] 2027-01-01 현재 세션 꺼내기를 인터페이스로: Service는 이 인터페이스만 주입받고 구현(세션 저장소)은 바꿀 수 있게
package com.ekl.framework.session;

import java.util.UUID;

/**
 * The signed-in person's session context, taken out at the entrance of a Service method (and by the request filter).
 * BLOs receive the {@link SessionContext} as an argument and never look it up themselves.
 */
public interface CurrentSession {
    /** The session's context; 401 when there is no such session for that account (or it is no longer valid). */
    SessionContext current(String sessionId, UUID accountId);

    /** The context of the request; 409 ASSIGNMENT_CHANGED when another tab switched the assignment meanwhile. */
    SessionContext current(RequestActor actor);

    /** The implementation over a session store (for tests that build objects without Spring). */
    static CurrentSession over(SessionStore sessions, SessionValidator validator, String recheck) {
        return new StoredCurrentSession(sessions, validator, recheck);
    }
}
