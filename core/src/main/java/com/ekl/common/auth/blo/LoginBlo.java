// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.auth.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.common.auth.SessionContext;

public interface LoginBlo {
    Optional<LoginIdentity> authenticate(UUID organizationId, String employeeNumber, String password);

    SessionContext openSession(String sessionId, LoginIdentity identity);

    SessionContext current(String sessionId, UUID accountId);

    List<AssignmentSummary> assignments(String sessionId, UUID accountId);

    SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision);
}
