// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.session.SessionValidator;

/** Also the framework's {@link SessionValidator}: the database check of a stale session context. */
public interface LoginDao extends SessionValidator {
    Optional<Credential> findLocalCredential(UUID organizationId, String employeeNumber);

    /** True while sign-in for this subject is temporarily locked after repeated failures. */
    boolean locked(UUID organizationId, byte[] subject);

    void recordFailure(UUID organizationId, byte[] subject, int maxFailures, long windowSeconds, long lockSeconds);

    void clearFailures(UUID organizationId, byte[] subject);

    /**
     * The account, employment and assignment as the database has them now, or empty when the account is inactive,
     * the employment ended or {@code authVersion} is no longer the account's. The assignment is null when
     * {@code assignmentId} is null or no longer valid for that employment. The revision is left 0 for the caller.
     */
    @Override
    Optional<SessionContext> validContext(UUID accountId, UUID employmentId, long authVersion, UUID assignmentId);

    /** Accounts with an assignment in this department (sessions to check again after the department changed). */
    java.util.List<UUID> accountsAssignedTo(UUID departmentId);

    record Credential(LoginIdentity identity, String passwordHash) {
        @Override
        public String toString() {
            return "Credential[redacted]";
        }
    }
}
