// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
// [S090] 2026-12-30 현재 세션 꺼내기를 LoginBlo에서 framework/session으로 옮김: Service 입구에서 한 번 부름
// [S098] 2027-01-01 CurrentSession 인터페이스의 구현으로: 세션 저장소(Redis)에서 꺼냄, 동작 그대로
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.session;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.UnauthorizedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Component;

/** {@link CurrentSession} over the session store (Redis in operation). */
@Component
class StoredCurrentSession implements CurrentSession {
    private final SessionStore sessions;
    private final SessionValidator validator;
    private final Duration recheck;

    StoredCurrentSession(SessionStore sessions, SessionValidator validator, @Value("${ekl.session.recheck:}") String recheck) {
        this.sessions = sessions;
        this.validator = validator;
        this.recheck = recheck == null || recheck.isBlank() ? null : DurationStyle.detectAndParse(recheck);
    }

    /**
     * Read from the session in Redis. The database is asked only when the context was marked stale (an account or
     * assignment change that Core made or the daily HR sync applied); no periodic polling. {@code ekl.session.recheck}
     * (unset by default) adds a periodic check, for tests that change rows directly.
     */
    @Override
    public SessionContext current(String sessionId, UUID accountId) {
        var stored = sessions.find(sessionId).filter(context -> context.accountId().equals(accountId))
                .orElseThrow(() -> new UnauthorizedException());
        var now = Instant.now();
        boolean stale = Instant.EPOCH.equals(stored.checkedAt());
        boolean due = recheck != null && !stored.checkedAt().plus(recheck).isAfter(now);
        if (!stale && !due) {
            return stored.context();
        }
        var valid = validator.validContext(accountId, stored.employmentId(), stored.authVersion(), stored.assignmentId());
        if (valid.isEmpty()) {
            sessions.clear(sessionId);
            throw new UnauthorizedException();
        }
        var checked = stored.checked(valid.get(), now);
        sessions.save(sessionId, checked);
        return checked.context();
    }

    @Override
    public SessionContext current(RequestActor actor) {
        var current = current(actor.sessionId(), actor.accountId());
        var entry = actor.context();
        if (entry != null && (entry.contextRevision() != current.contextRevision()
                || !Objects.equals(entry.assignmentId(), current.assignmentId()))) {
            var failure = new ConflictException();
            failure.code(ErrorCode.ASSIGNMENT_CHANGED);
            throw failure;
        }
        return current;
    }
}
