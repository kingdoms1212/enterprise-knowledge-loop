// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;

import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Repository;

/**
 * Spring Session's Redis repository. The context is one session attribute, so it lives and expires with the session;
 * saves send only changed attributes, so this never overwrites what the request's own session object writes.
 */
@Repository
class SessionStoreDaoImpl implements SessionStoreDao {
    static final String ATTRIBUTE = "ekl.sessionContext";
    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    SessionStoreDaoImpl(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    @Override
    public Optional<StoredSessionContext> find(String sessionId) {
        var session = sessions.findById(sessionId);
        return session == null ? Optional.empty()
                : Optional.ofNullable(session.getAttribute(ATTRIBUTE) instanceof StoredSessionContext stored ? stored : null);
    }

    @Override
    public boolean save(String sessionId, StoredSessionContext context) {
        return update(sessions, sessionId, context);
    }

    @Override
    public void clear(String sessionId) {
        update(sessions, sessionId, null);
    }

    @Override
    public int markStale(Iterable<UUID> accountIds) {
        int marked = 0;
        for (var account : accountIds) {
            for (var id : sessions.findByPrincipalName(account.toString()).keySet()) {
                var stored = find(id);
                if (stored.isPresent() && update(sessions, id, stored.get().stale())) marked++;
            }
        }
        return marked;
    }

    @Override
    public int endAll(Iterable<UUID> accountIds) {
        int ended = 0;
        for (var account : accountIds) {
            for (var id : sessions.findByPrincipalName(account.toString()).keySet()) {
                sessions.deleteById(id);
                ended++;
            }
        }
        return ended;
    }

    private static <S extends Session> boolean update(FindByIndexNameSessionRepository<S> repository, String sessionId,
                                                      StoredSessionContext context) {
        var session = repository.findById(sessionId);
        if (session == null) return false;
        if (context == null) session.removeAttribute(ATTRIBUTE);
        else session.setAttribute(ATTRIBUTE, context);
        repository.save(session);
        return true;
    }
}
