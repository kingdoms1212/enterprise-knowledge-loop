// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
// [S090] 2026-12-30 현재 세션 꺼내기는 framework/session(CurrentSession)으로
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.common.auth.blo;

import com.ekl.common.auth.AccountCredential;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.exception.BadRequestException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.TooManyRequestsException;
import com.ekl.framework.exception.UnauthorizedException;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.dao.AuthDao;
import com.ekl.common.auth.dao.AccountQueryDao;
import com.ekl.common.auth.dao.LoginDao;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.SessionStore;
import com.ekl.framework.session.StoredSessionContext;
import com.ekl.framework.util.Hashes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class LoginBloImpl implements LoginBlo {
    private final LoginDao dao;
    private final AccountQueryDao accounts;
    private final SessionStore sessions;
    private final CurrentSession currentSession;
    private final AuthDao assignments;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    private final int maxFailures;
    private final long windowSeconds;
    private final long lockSeconds;

    LoginBloImpl(LoginDao dao, AccountQueryDao accounts, SessionStore sessions, CurrentSession currentSession, AuthDao assignments,
                 PasswordEncoder passwords,
                 @Value("${ekl.login.max-failures:5}") int maxFailures,
                 @Value("${ekl.login.failure-window-seconds:900}") long windowSeconds,
                 @Value("${ekl.login.lock-seconds:300}") long lockSeconds) {
        this.dao = dao;
        this.accounts = accounts;
        this.sessions = sessions;
        this.currentSession = currentSession;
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
        var subject = Hashes.sha256((organizationId + ":" + employeeNumber.strip()).getBytes(StandardCharsets.UTF_8));
        if (dao.locked(organizationId, subject)) {
            var failure = new TooManyRequestsException();
            failure.code(ErrorCode.LOGIN_LOCKED);
            throw failure;
        }
        var credential = accounts.findLocalCredential(organizationId, employeeNumber);
        var hash = credential.map(AccountCredential::passwordHash).orElse(dummyHash);
        try {
            if (passwords.matches(password, hash) && credential.isPresent()) {
                dao.clearFailures(organizationId, subject);
                return credential.map(AccountCredential::identity);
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
        var valid = accounts.validContext(identity.accountId(), identity.employmentId(), identity.authVersion(), selected)
                .orElseThrow(() -> new UnauthorizedException());
        var stored = new StoredSessionContext(valid.organizationId(), valid.accountId(), valid.employmentId(),
                valid.employeeNumber(), valid.displayName(), valid.assignmentId(), 1, identity.authVersion(),
                Instant.now());
        if (!sessions.save(sessionId, stored)) {
            throw new UnauthorizedException();
        }
        return stored.context();
    }

    /** The session context; the lookup itself is the framework's (CurrentSession). */
    @Override
    public SessionContext current(String sessionId, UUID accountId) {
        return currentSession.current(sessionId, accountId);
    }

    @Override
    public List<AssignmentSummary> assignments(String sessionId, UUID accountId) {
        var context = current(sessionId, accountId);
        return assignments.findActiveAssignments(context.organizationId(), accountId, context.employmentId());
    }

    @Override
    public SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision) {
        if (assignmentId == null || expectedRevision < 1) {
            throw new BadRequestException();
        }
        var context = current(sessionId, accountId);
        if (context.contextRevision() != expectedRevision) {
            throw new ConflictException();
        }
        var stored = sessions.find(sessionId).orElseThrow(() -> new UnauthorizedException());
        var valid = accounts.validContext(accountId, stored.employmentId(), stored.authVersion(), assignmentId)
                .orElseThrow(() -> new UnauthorizedException());
        if (valid.assignmentId() == null) {
            throw new ForbiddenException();
        }
        // Two tabs switching at the same moment: the later write wins and both see its revision on the next request.
        var switched = stored.checked(valid, Instant.now()).withAssignment(assignmentId, Instant.now());
        if (!sessions.save(sessionId, switched)) {
            throw new UnauthorizedException();
        }
        return switched.context();
    }

    @Override
    public int recheckDepartment(UUID departmentId) {
        return sessions.markStale(accounts.accountsAssignedTo(departmentId));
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
