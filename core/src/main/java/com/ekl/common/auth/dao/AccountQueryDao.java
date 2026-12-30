// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 로그인·세션 재확인에 쓰는 계정 조회(쓰기 없음)
package com.ekl.common.auth.dao;

import com.ekl.common.auth.AccountCredential;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.session.SessionValidator;

/** Also the framework's {@link SessionValidator}: the database check of a stale session context. */
public interface AccountQueryDao extends SessionValidator {

    Optional<AccountCredential> findLocalCredential(UUID organizationId, String employeeNumber);

    /**
     * The account, employment and assignment as the database has them now, or empty when the account is inactive,
     * the employment ended or {@code authVersion} is no longer the account's. The assignment is null when
     * {@code assignmentId} is null or no longer valid for that employment. The revision is left 0 for the caller.
     */
    @Override
    Optional<SessionContext> validContext(UUID accountId, UUID employmentId, long authVersion, UUID assignmentId);

    /** Accounts with an assignment in this department (sessions to check again after the department changed). */
    java.util.List<UUID> accountsAssignedTo(UUID departmentId);

}
