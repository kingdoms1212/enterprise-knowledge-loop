// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
package com.ekl.common.auth.blo;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.dao.AuthDao;
import com.ekl.common.auth.dao.LoginDao;
import com.ekl.common.support.service.LocalBlobStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class LoginBloImpl implements LoginBlo {
    private final LoginDao dao;
    private final AuthDao assignments;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    private final int maxFailures;
    private final long windowSeconds;
    private final long lockSeconds;

    LoginBloImpl(LoginDao dao, AuthDao assignments, PasswordEncoder passwords,
                 @Value("${ekl.login.max-failures:5}") int maxFailures,
                 @Value("${ekl.login.failure-window-seconds:900}") long windowSeconds,
                 @Value("${ekl.login.lock-seconds:300}") long lockSeconds) {
        this.dao = dao;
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
        if (!dao.openContext(sessionId, identity, selected)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return current(sessionId, identity.accountId());
    }

    @Override
    public SessionContext current(String sessionId, UUID accountId) {
        return dao.findContext(sessionId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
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
        if (!dao.selectAssignment(sessionId, accountId, assignmentId, expectedRevision)) {
            if (current(sessionId, accountId).contextRevision() != expectedRevision) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return current(sessionId, accountId);
    }
}
