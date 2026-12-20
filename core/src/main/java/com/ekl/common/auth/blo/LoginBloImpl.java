// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
package com.ekl.common.auth.blo;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.convert.DurationStyle;
import java.util.Collection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.dao.AuthDao;
import com.ekl.common.auth.dao.LoginDao;
import com.ekl.common.auth.dao.SessionStoreDao;
import com.ekl.common.auth.dao.StoredSessionContext;
import com.ekl.common.support.service.LocalBlobStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class LoginBloImpl implements LoginBlo {
    private final LoginDao dao;
    private final SessionStoreDao sessions;
    private final Duration recheck;
    private final AuthDao assignments;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    private final int maxFailures;
    private final long windowSeconds;
    private final long lockSeconds;

    LoginBloImpl(LoginDao dao, SessionStoreDao sessions, AuthDao assignments, PasswordEncoder passwords,
                 @Value("${ekl.session.recheck:}") String recheck,
                 @Value("${ekl.login.max-failures:5}") int maxFailures,
                 @Value("${ekl.login.failure-window-seconds:900}") long windowSeconds,
                 @Value("${ekl.login.lock-seconds:300}") long lockSeconds) {
        this.dao = dao;
        this.sessions = sessions;
        this.recheck = recheck == null || recheck.isBlank() ? null : DurationStyle.detectAndParse(recheck);
        this.assignments = assignments;
        this.passwords = passwords;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
        this.maxFailures = maxFailures;
        this.windowSeconds = windowSeconds;
        this.lockSeconds = lockSeconds;
    }

    @Override
    public Optional<LoginIdentity> authenticate(UUID organizationId, String employeeNumber, String password) {
        if (organizationId == null || employeeNumber == null || employeeNumber.isBlank() || employeeNumber.length() > 100
                || password == null || password.isEmpty() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return Optional.empty();
        }
        // Throttling is keyed by organization and employee number whether or not the account exists, so the
        // response never tells which employee numbers are valid.
        var subject = LocalBlobStore.sha256((organizationId + ":" + employeeNumber.strip()).getBytes(StandardCharsets.UTF_8));
        if (dao.locked(organizationId, subject)) {
            var failure = new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            failure.getBody().setProperty("code", "LOGIN_LOCKED");
            throw failure;
        }
        var credential = dao.findLocalCredential(organizationId, employeeNumber);
        var hash = credential.map(LoginDao.Credential::passwordHash).orElse(dummyHash);
        try {
            if (passwords.matches(password, hash) && credential.isPresent()) {
                dao.clearFailures(organizationId, subject);
                return credential.map(LoginDao.Credential::identity);
            }
        } catch (IllegalArgumentException unusableHash) {
            // A malformed or unsupported stored credential cannot authenticate.
        }
        dao.recordFailure(organizationId, subject, maxFailures, windowSeconds, lockSeconds);
        return Optional.empty();
    }

    @Override
    public SessionContext openSession(String sessionId, LoginIdentity identity) {
        var active = assignments.findActiveAssignments(identity.organizationId(), identity.accountId(),
                identity.employmentId());
        var selected = active.size() == 1 ? active.getFirst().id() : null;
        var valid = dao.validContext(identity.accountId(), identity.employmentId(), identity.authVersion(), selected)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        var stored = new StoredSessionContext(valid.organizationId(), valid.accountId(), valid.employmentId(),
                valid.employeeNumber(), valid.displayName(), valid.assignmentId(), 1, identity.authVersion(),
                Instant.now());
        if (!sessions.save(sessionId, stored)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return stored.context();
    }

    /**
     * Read from the session in Redis. The database is asked only when the context was marked stale (an account or
     * assignment change that Core made or the daily HR sync applied); no periodic polling. {@code ekl.session.recheck}
     * (unset by default) adds a periodic check, for tests that change rows directly.
     */
    @Override
    public SessionContext current(String sessionId, UUID accountId) {
        var stored = sessions.find(sessionId).filter(context -> context.accountId().equals(accountId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        var now = Instant.now();
        boolean stale = Instant.EPOCH.equals(stored.checkedAt());
        boolean due = recheck != null && !stored.checkedAt().plus(recheck).isAfter(now);
        if (!stale && !due) {
            return stored.context();
        }
        var valid = dao.validContext(accountId, stored.employmentId(), stored.authVersion(), stored.assignmentId());
        if (valid.isEmpty()) {
            sessions.clear(sessionId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        var checked = stored.checked(valid.get(), now);
        sessions.save(sessionId, checked);
        return checked.context();
    }

    @Override
    public List<AssignmentSummary> assignments(String sessionId, UUID accountId) {
        var context = current(sessionId, accountId);
        return assignments.findActiveAssignments(context.organizationId(), accountId, context.employmentId());
    }

    @Override
    public SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision) {
        if (assignmentId == null || expectedRevision < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var context = current(sessionId, accountId);
        if (context.contextRevision() != expectedRevision) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var stored = sessions.find(sessionId).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        var valid = dao.validContext(accountId, stored.employmentId(), stored.authVersion(), assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (valid.assignmentId() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        // Two tabs switching at the same moment: the later write wins and both see its revision on the next request.
        var switched = stored.checked(valid, Instant.now()).withAssignment(assignmentId, Instant.now());
        if (!sessions.save(sessionId, switched)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return switched.context();
    }

    @Override
    public int recheckDepartment(UUID departmentId) {
        return sessions.markStale(dao.accountsAssignedTo(departmentId));
    }

    @Override
    public int recheckAccounts(Collection<UUID> accountIds) {
        return sessions.markStale(accountIds);
    }

    @Override
    public int endSessions(Collection<UUID> accountIds) {
        return sessions.endAll(accountIds);
    }
}
