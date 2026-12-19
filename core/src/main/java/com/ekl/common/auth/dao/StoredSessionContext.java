// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
package com.ekl.common.auth.dao;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;

/**
 * The session context kept inside the Redis session: who signed in, under which employment and assignment, and when
 * the database last confirmed they are still valid. {@code authVersion} is the account's version at sign-in; a
 * password or role change raises it in the database and the next check ends the session.
 */
public record StoredSessionContext(UUID organizationId, UUID accountId, UUID employmentId, String employeeNumber,
                                   String displayName, UUID assignmentId, long contextRevision, long authVersion,
                                   Instant checkedAt) implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    public SessionContext context() {
        return new SessionContext(organizationId, accountId, employmentId, employeeNumber, displayName, assignmentId,
                contextRevision);
    }

    public StoredSessionContext checked(SessionContext valid, Instant at) {
        return new StoredSessionContext(organizationId, accountId, employmentId, valid.employeeNumber(),
                valid.displayName(), valid.assignmentId(), contextRevision, authVersion, at);
    }

    public StoredSessionContext withAssignment(UUID assignment, Instant at) {
        return new StoredSessionContext(organizationId, accountId, employmentId, employeeNumber, displayName, assignment,
                contextRevision + 1, authVersion, at);
    }

    public StoredSessionContext stale() {
        return new StoredSessionContext(organizationId, accountId, employmentId, employeeNumber, displayName,
                assignmentId, contextRevision, authVersion, Instant.EPOCH);
    }
}
