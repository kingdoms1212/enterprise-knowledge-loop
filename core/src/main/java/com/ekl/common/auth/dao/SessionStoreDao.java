// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;

/** The session context inside the shared session store (Redis). Every Core server reads and writes the same one. */
public interface SessionStoreDao {

    /** The context of a live session, or empty when the session expired, ended or has no context. */
    Optional<StoredSessionContext> find(String sessionId);

    /** Stores the context in a live session. False when the session no longer exists. */
    boolean save(String sessionId, StoredSessionContext context);

    /** Removes the context but keeps the session, so the person can still sign out; requests answer 401. */
    void clear(String sessionId);

    /** Marks the contexts of every session of these accounts for a database check on their next request. */
    int markStale(Iterable<UUID> accountIds);

    /** Deletes every session of these accounts. Returns how many ended. */
    int endAll(Iterable<UUID> accountIds);
}
