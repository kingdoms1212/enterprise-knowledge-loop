// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
// [S099] 2027-01-01 업무 예외 타입으로 확인
package com.ekl.common.auth.blo;

import com.ekl.common.auth.AccountCredential;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.dao.AuthDao;
import com.ekl.common.auth.dao.AccountQueryDao;
import com.ekl.common.auth.dao.LoginDao;
import com.ekl.framework.session.SessionStore;
import com.ekl.framework.session.StoredSessionContext;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.ekl.framework.exception.UnauthorizedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The session filter reads the context from the session store and asks the database only after a change marked it. */
class SessionContextCacheTest {
    private static final UUID ORG = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID EMPLOYMENT = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final UUID DEPARTMENT = UUID.randomUUID();

    private final Database database = new Database();
    private final Sessions sessions = new Sessions();

    @Test
    void contextComesFromTheSessionUntilAChangeMarksIt() {
        var login = login(null);
        var opened = login.openSession("s1", identity());
        assertThat(opened.assignmentId()).isEqualTo(FIRST);
        int afterSignIn = database.checks.get();

        for (int i = 0; i < 5; i++) assertThat(login.current("s1", ACCOUNT).assignmentId()).isEqualTo(FIRST);
        assertThat(database.checks.get()).as("no database query per request").isEqualTo(afterSignIn);

        // A change Core made to the department: the sessions of its people are checked on their next request.
        database.assignmentValid = false;
        assertThat(login.recheckDepartment(DEPARTMENT)).isEqualTo(1);
        assertThat(login.current("s1", ACCOUNT).assignmentId()).isNull();
        assertThat(database.checks.get()).isEqualTo(afterSignIn + 1);

        // Daily HR sync changed the person's assignment: checked once on the next request, then from the session again.
        database.assignmentValid = true;
        assertThat(login.recheckAccounts(List.of(ACCOUNT))).isEqualTo(1);
        login.current("s1", ACCOUNT);
        login.current("s1", ACCOUNT);
        assertThat(database.checks.get()).isEqualTo(afterSignIn + 2);
    }

    @Test
    void aLeftAccountsSessionsEndAtOnceWithoutPolling() {
        var login = login(null);
        login.openSession("s1", identity());
        login.openSession("s2", identity());
        assertThat(login.endSessions(List.of(ACCOUNT))).isEqualTo(2);
        assertThatThrownBy(() -> login.current("s1", ACCOUNT)).hasMessageContaining("401");
        assertThatThrownBy(() -> login.current("s2", ACCOUNT)).hasMessageContaining("401");
    }

    @Test
    void zeroRecheckAsksTheDatabaseEveryTimeAndAnInvalidAccountEndsTheContext() {
        var login = login("0s");
        login.openSession("s1", identity());
        int afterSignIn = database.checks.get();
        login.current("s1", ACCOUNT);
        login.current("s1", ACCOUNT);
        assertThat(database.checks.get()).isEqualTo(afterSignIn + 2);

        database.accountValid = false;
        assertThatThrownBy(() -> login.current("s1", ACCOUNT)).isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("401");
        assertThat(sessions.contexts).doesNotContainKey("s1");
        // The context is gone: later requests are refused without asking the database again.
        int afterRevoke = database.checks.get();
        assertThatThrownBy(() -> login.current("s1", ACCOUNT)).hasMessageContaining("401");
        assertThat(database.checks.get()).isEqualTo(afterRevoke);
    }

    @Test
    void anotherAccountCannotUseTheSessionAndSwitchingRaisesTheRevision() {
        var login = login(null);
        login.openSession("s1", identity());
        assertThatThrownBy(() -> login.current("s1", UUID.randomUUID())).hasMessageContaining("401");

        var switched = login.selectAssignment("s1", ACCOUNT, SECOND, 1);
        assertThat(switched.assignmentId()).isEqualTo(SECOND);
        assertThat(switched.contextRevision()).isEqualTo(2);
        assertThat(login.current("s1", ACCOUNT).assignmentId()).isEqualTo(SECOND);
        assertThatThrownBy(() -> login.selectAssignment("s1", ACCOUNT, FIRST, 1)).hasMessageContaining("409");
    }

    private LoginBloImpl login(String recheck) {
        PasswordEncoder passwords = new PasswordEncoder() {
            @Override public String encode(CharSequence raw) { return "x"; }
            @Override public boolean matches(CharSequence raw, String encoded) { return false; }
        };
        AuthDao assignments = new AuthDao() {
            @Override public List<AssignmentSummary> findActiveAssignments(UUID organizationId, UUID accountId) {
                return List.of();
            }
            @Override public List<AssignmentSummary> findActiveAssignments(UUID organizationId, UUID accountId,
                                                                          UUID employmentId) {
                return List.of(new AssignmentSummary(FIRST, DEPARTMENT, "Support", "PRIMARY"));
            }
        };
        return new LoginBloImpl(database, database, sessions, com.ekl.framework.session.CurrentSession.over(sessions, database, recheck),
                assignments, passwords, 5, 900, 300);
    }

    private static LoginIdentity identity() {
        return new LoginIdentity(ORG, ACCOUNT, EMPLOYMENT, 7);
    }

    private static final class Database implements LoginDao, AccountQueryDao {
        final AtomicInteger checks = new AtomicInteger();
        boolean accountValid = true;
        boolean assignmentValid = true;

        @Override
        public Optional<SessionContext> validContext(UUID accountId, UUID employmentId, long authVersion, UUID assignmentId) {
            checks.incrementAndGet();
            if (!accountValid || authVersion != 7) return Optional.empty();
            var assignment = assignmentValid && (FIRST.equals(assignmentId) || SECOND.equals(assignmentId)) ? assignmentId : null;
            return Optional.of(new SessionContext(ORG, accountId, employmentId, "00042", "Kim", assignment, 0));
        }

        @Override
        public List<UUID> accountsAssignedTo(UUID departmentId) {
            return DEPARTMENT.equals(departmentId) ? List.of(ACCOUNT) : List.of();
        }

        @Override public Optional<AccountCredential> findLocalCredential(UUID organizationId, String employeeNumber) { return Optional.empty(); }
        @Override public boolean locked(UUID organizationId, byte[] subject) { return false; }
        @Override public void recordFailure(UUID organizationId, byte[] subject, int max, long window, long lock) { }
        @Override public void clearFailures(UUID organizationId, byte[] subject) { }
    }

    private static final class Sessions implements SessionStore {
        final Map<String, StoredSessionContext> contexts = new HashMap<>();

        @Override public Optional<StoredSessionContext> find(String sessionId) {
            return Optional.ofNullable(contexts.get(sessionId));
        }
        @Override public boolean save(String sessionId, StoredSessionContext context) {
            contexts.put(sessionId, context);
            return true;
        }
        @Override public void clear(String sessionId) {
            contexts.remove(sessionId);
        }
        @Override public int endAll(Iterable<UUID> accountIds) {
            var accounts = new ArrayList<UUID>();
            accountIds.forEach(accounts::add);
            int before = contexts.size();
            contexts.values().removeIf(context -> accounts.contains(context.accountId()));
            return before - contexts.size();
        }
        @Override public int markStale(Iterable<UUID> accountIds) {
            var accounts = new ArrayList<UUID>();
            accountIds.forEach(accounts::add);
            int marked = 0;
            for (var entry : contexts.entrySet()) {
                if (accounts.contains(entry.getValue().accountId())) {
                    entry.setValue(entry.getValue().stale());
                    marked++;
                }
            }
            return marked;
        }
    }
}
