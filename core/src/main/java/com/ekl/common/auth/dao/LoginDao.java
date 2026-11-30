// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.LoginIdentity;
import com.ekl.common.auth.SessionContext;

public interface LoginDao {
    Optional<Credential> findLocalCredential(UUID organizationId, String employeeNumber);

    /** True while sign-in for this subject is temporarily locked after repeated failures. */
    boolean locked(UUID organizationId, byte[] subject);

    void recordFailure(UUID organizationId, byte[] subject, int maxFailures, long windowSeconds, long lockSeconds);

    void clearFailures(UUID organizationId, byte[] subject);

    boolean openContext(String sessionId, LoginIdentity identity, UUID assignmentId);

    Optional<SessionContext> findContext(String sessionId, UUID accountId);

    boolean selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision);

    record Credential(LoginIdentity identity, String passwordHash) {
        @Override
        public String toString() {
            return "Credential[redacted]";
        }
    }
}
